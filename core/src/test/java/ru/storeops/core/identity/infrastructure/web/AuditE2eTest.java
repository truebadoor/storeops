package ru.storeops.core.identity.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.Role;

/**
 * E2E /api/audit: событие из outbox → строка audit_log → чтение с фильтрами
 * entityType/entityId/action/networkId/from/to, пагинация, права
 * (ADMIN, DISPATCHER, OPERATIONS_HEAD — да; TECHNICIAN, аноним — нет).
 */
class AuditE2eTest extends IdentityE2eSupport {

    private static final String TECH_PASSWORD = "tech-pass-123";

    @Test
    void audit_afterUserCreationViaOutbox_listsEntriesWithActor() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        // создаём пользователя через API → событие user.created в outbox
        String username = "aud-" + suffix();
        var created = parseBody(perform(postWithAuth("/api/users", token, Map.of(
                "username", username, "password", TECH_PASSWORD,
                "fullName", "Аудируемый Техник",
                "roles", List.of("TECHNICIAN"),
                "contractorId", newContractor().toString()))));
        String userId = (String) created.get("id");

        // до tick() аудита ещё нет
        assertThat(auditRows("user", userId, "user.created", null)).isEmpty();
        drainOutboxToAudit();

        // читаем через API
        var page = parseBody(perform(get("/api/audit?entityType=user&entityId=" + userId, token)));
        var content = contentOf(page);
        assertThat(content).hasSize(1);
        assertThat(content.getFirst()).containsEntry("action", "user.created")
                .containsEntry("entityType", "user")
                .containsEntry("entityId", userId);
        assertThat(content.getFirst().get("actorUserId")).isEqualTo(admin.id().toString());
        assertThat(content.getFirst().get("actorUsername")).isEqualTo(admin.username());
        @SuppressWarnings("unchecked")
        var payload = (Map<String, Object>) content.getFirst().get("payload");
        assertThat(payload).containsEntry("username", username);
    }

    @Test
    void audit_actionFilter_isolatesLoginEvents() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        loginAndGetToken(admin.username(), ADMIN_PASSWORD); // ещё один login_success
        drainOutboxToAudit();

        var byAction = parseBody(perform(get(
                "/api/audit?action=login_success&entityType=auth&entityId=" + admin.id() + "&size=100", token)));

        var actions = contentOf(byAction).stream()
                .map(row -> (String) row.get("action")).toList();
        assertThat(actions).isNotEmpty();
        assertThat(actions).allSatisfy(action -> assertThat(action).isEqualTo("login_success"));
    }

    @Test
    void audit_networkIdFilter_selectsScopedEntries() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var network = newNetwork();

        var manager = parseBody(perform(postWithAuth("/api/users", token, Map.of(
                "username", "nm-aud-" + suffix(), "password", "nm-pass-12345",
                "fullName", "Менеджер Сети Для Аудита",
                "roles", List.of("NETWORK_MANAGER"),
                "networkId", network.toString()))));
        drainOutboxToAudit();
        String managerId = (String) manager.get("id");

        assertThat(auditRows("user", managerId, "user.created", network)).hasSize(1);
        assertThat(auditRows("user", managerId, "user.created", UUID.randomUUID())).isEmpty();

        var viaApi = parseBody(perform(get(
                "/api/audit?action=user.created&networkId=" + network + "&size=100", token)));
        assertThat(contentOf(viaApi))
                .anySatisfy(row -> assertThat(row.get("entityId")).isEqualTo(managerId));
    }

    @Test
    void audit_fromToRangeFilters_byFixedClock() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var now = java.time.Instant.now(); // ≈ wallBase (часы выровнены в базовом классе)

        drainOutboxToAudit();

        // from в будущем — пусто
        var futureOnly = parseBody(perform(get(
                "/api/audit?entityType=auth&entityId=" + admin.id() + "&from=" + now.plusSeconds(3600), token)));
        assertThat(contentOf(futureOnly)).isEmpty();

        // to в прошлом (до всех записей теста) — пусто
        var pastOnly = parseBody(perform(get(
                "/api/audit?entityType=auth&entityId=" + admin.id() + "&to=" + now.minusSeconds(3600), token)));
        assertThat(contentOf(pastOnly)).isEmpty();

        // окно, включающее записи теста, — есть
        var window = parseBody(perform(get(
                "/api/audit?entityType=auth&entityId=" + admin.id()
                        + "&from=" + now.minusSeconds(3600) + "&to=" + now.plusSeconds(3600), token)));
        assertThat(contentOf(window)).isNotEmpty();
    }

    @Test
    void audit_pagination_withSizeParam() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        for (int i = 0; i < 3; i++) {
            perform(postWithAuth("/api/users", token, Map.of(
                    "username", "pg-" + i + "-" + suffix(), "password", TECH_PASSWORD,
                    "fullName", "Пейджинг " + i,
                    "roles", List.of("TECHNICIAN"),
                    "contractorId", newContractor().toString())));
        }
        drainOutboxToAudit();

        var page0 = parseBody(perform(get(
                "/api/audit?action=user.created&entityType=user&size=2&sort=occurredAt:desc", token)));

        assertThat(contentOf(page0)).hasSize(2);
        assertThat((Integer) page0.get("size")).isEqualTo(2);
        assertThat(((Number) page0.get("totalElements")).longValue()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void audit_roles_adminDispatcherOperationsHeadAllowed_technicianAndAnonymousForbidden() {
        var admin = seedAdmin();
        String adminToken = tokenOf(admin, ADMIN_PASSWORD);
        var dispatcher = seedUser("ad-disp-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER),
                newNetwork(), null, null);
        var operationsHead = seedUser("ad-head-" + suffix(), "head-pass-123",
                Set.of(Role.OPERATIONS_HEAD), newNetwork(), null, null);
        var technician = seedUser("ad-tech-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, newContractor());

        assertThat(perform(get("/api/audit", adminToken)).getResponse().getStatus()).isEqualTo(200);
        assertThat(perform(get("/api/audit", tokenOf(dispatcher, "disp-pass-123")))
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(perform(get("/api/audit", tokenOf(operationsHead, "head-pass-123")))
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(perform(get("/api/audit", tokenOf(technician, TECH_PASSWORD)))
                .getResponse().getStatus()).isEqualTo(403);
        assertThat(perform(get("/api/audit", null)).getResponse().getStatus()).isEqualTo(401);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> contentOf(Map<String, Object> pageBody) {
        return (List<Map<String, Object>>) pageBody.get("content");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postWithAuth(
            String url, String token, Object body) {
        var request = post(url, body);
        request.header("Authorization", "Bearer " + token);
        return request;
    }
}
