package ru.storeops.core.identity.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * E2E контракта аутентификации: реальный HTTP-логин, /api/me, corner-cases
 * (неверный пароль, неактивный пользователь, истёкший/подделанный токен),
 * stateless-семантика (токен живёт до конца TTL даже после деактивации).
 * Login-события пишутся в append-only audit_log.
 */
class AuthE2eTest extends IdentityE2eSupport {

    @Autowired
    ru.storeops.core.identity.infrastructure.persistence.SpringDataUserRepository springDataUsers;

    @Test
    void login_withValidCredentials_returnsTokenAndProfile_andWritesSuccessAudit() {
        var admin = seedAdmin();

        var result = perform(post("/auth/login",
                Map.of("username", admin.username(), "password", ADMIN_PASSWORD)));

        var body = parseBody(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) body.get("token")).isNotBlank();

        @SuppressWarnings("unchecked")
        var profile = (Map<String, Object>) body.get("user");
        assertThat(profile.get("id")).isEqualTo(admin.id().toString());
        assertThat(profile.get("username")).isEqualTo(admin.username());
        assertThat((java.util.List<String>) profile.get("roles")).containsExactly("ADMIN");

        // audit: login_success записан напрямую writer'ом
        var rows = auditRows("auth", admin.id().toString(), "login_success", null);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().actorUsername()).isEqualTo(admin.username());
        assertThat(rows.getFirst().payload()).containsEntry("outcome", "success");
    }

    @Test
    void login_withWrongPassword_returnsProblemJson401_andWritesFailureAudit() throws Exception {
        var admin = seedAdmin();

        mockMvc.perform(post("/auth/login", Map.of("username", admin.username(), "password", "wrong-pass-99")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Неверное имя пользователя или пароль"));

        var rows = auditRows("auth", admin.id().toString(), "login_failure", null);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().payload()).containsEntry("outcome", "failure");
    }

    @Test
    void login_unknownUser_returns401_andWritesFailureAuditWithUsername() throws Exception {
        mockMvc.perform(post("/auth/login", Map.of("username", "ghost-" + suffix(), "password", "whatever-123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Неверное имя пользователя или пароль"));

        var failureRows = auditRows("auth", null, "login_failure", null);
        assertThat(failureRows).anySatisfy(row -> {
            assertThat(row.actorUserId()).isNull();
            assertThat(row.actorUsername()).startsWith("ghost-");
            assertThat(row.entityId()).startsWith("ghost-");
        });
    }

    @Test
    void login_inactiveUser_returns401_accountDisabled() throws Exception {
        var tech = seedUser("off-" + suffix(), "tech-pass-123", Set.of(Role.TECHNICIAN),
                null, null, newContractor());
        var record = springDataUsers.findById(tech.id()).orElseThrow();
        record.isActive(false);
        springDataUsers.save(record);

        mockMvc.perform(post("/auth/login", Map.of("username", tech.username(), "password", "tech-pass-123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Учётная запись отключена"));

        assertThat(auditRows("auth", tech.id().toString(), "login_failure", null)).hasSize(1);
    }

    @Test
    void me_returnsPrincipalFromTokenIssuedByRealLogin() throws Exception {
        var admin = seedAdmin();
        String token = loginAndGetToken(admin.username(), ADMIN_PASSWORD);

        mockMvc.perform(get("/api/me", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(admin.id().toString()))
                .andExpect(jsonPath("$.username").value(admin.username()))
                .andExpect(jsonPath("$.roles[0]").value("ADMIN"));
    }

    @Test
    void me_withNetworkManager_showsNetworkScope() throws Exception {
        var networkId = newNetwork();
        var manager = seedUser("nm-" + suffix(), "nm-pass-12345", Set.of(Role.NETWORK_MANAGER),
                networkId, null, null);
        String token = loginAndGetToken(manager.username(), "nm-pass-12345");

        mockMvc.perform(get("/api/me", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.networkId").value(networkId.toString()));
    }

    @Test
    void me_withoutToken_returnsProblemJson401() throws Exception {
        mockMvc.perform(get("/api/me", null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Требуется аутентификация"));
    }

    @Test
    void expiredToken_wallClock_isRejectedWith401() throws Exception {
        var admin = seedAdmin();
        var principal = new CurrentUser(admin.id(), admin.username(), admin.fullName(),
                Set.of(Role.ADMIN), null, null, null);

        // токен, истёкший по настенным часам (decoder отклоняет exp раньше ClockPort)
        TestClockConfiguration.CLOCK.set(wallBase.minus(Duration.ofHours(2)));
        String token = tokenAdapter.issue(principal);
        TestClockConfiguration.CLOCK.set(wallBase);

        mockMvc.perform(get("/api/me", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clockExhaustedToken_rejectedWith401_not500() throws Exception {
        var admin = seedAdmin();
        var principal = new CurrentUser(admin.id(), admin.username(), admin.fullName(),
                Set.of(Role.ADMIN), null, null, null);
        String token = tokenAdapter.issue(principal);

        // часы теста ушли за TTL: ClockPort-проверка в JwtTokenAdapter отклоняет токен;
        // InvalidTokenException extends AuthenticationException → 401 (а не 500);
        // тело может отсутствовать — отклонение на уровне security-фильтра
        TestClockConfiguration.CLOCK.advance(Duration.ofMinutes(90));

        mockMvc.perform(get("/api/me", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedToken_isRejectedWith401() throws Exception {
        var admin = seedAdmin();
        String token = loginAndGetToken(admin.username(), ADMIN_PASSWORD);

        String[] parts = token.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"00000000-0000-0000-0000-000000000000\"}".getBytes());
        String tampered = parts[0] + "." + forgedPayload + "." + parts[2];

        mockMvc.perform(get("/api/me", tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSurvivesUserDeactivation_statelessUntilTtl() throws Exception {
        // Документированное решение (stateless): деактивация ПОСЛЕ выпуска токена не
        // отклоняет уже выпущенный токен — он валиден до конца TTL. Ревокация — фаза 2.
        var admin = seedAdmin();
        String token = loginAndGetToken(admin.username(), ADMIN_PASSWORD);

        var record = springDataUsers.findById(admin.id()).orElseThrow();
        record.isActive(false);
        springDataUsers.save(record);

        mockMvc.perform(get("/api/me", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(admin.username()));
    }
}
