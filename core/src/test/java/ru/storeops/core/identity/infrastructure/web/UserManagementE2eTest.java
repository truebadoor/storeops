package ru.storeops.core.identity.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.shared.domain.Role;

/**
 * E2E users API: ADMIN create/patch, DISPATCHER read-only, 409 дубликаты,
 * 400 валидация, 409 доменные инварианты скоупа, фильтры списка.
 */
class UserManagementE2eTest extends IdentityE2eSupport {

    private static final String TECH_PASSWORD = "tech-pass-123";

    @Test
    void admin_createsUser_returns201_andPersistsHashedPassword() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        String username = "tech-" + suffix();
        var contractorId = newContractor();

        var body = parseBody(perform(postWithAuth("/api/users", token, Map.of(
                "username", username,
                "password", TECH_PASSWORD,
                "fullName", "Техник Пилота",
                "email", username + "@contractor.test",
                "phone", "+7 900 555-66-77",
                "roles", List.of("TECHNICIAN"),
                "contractorId", contractorId.toString()))));

        assertThat(body.get("id")).isNotNull();
        assertThat(body.get("username")).isEqualTo(username);
        assertThat(body.get("isActive")).isEqualTo(true);
        assertThat((List<String>) body.get("roles")).containsExactly("TECHNICIAN");
        assertThat(body).doesNotContainKey("passwordHash");

        var stored = users().findByUsername(username).orElseThrow();
        assertThat(stored.passwordHash()).startsWith("$2"); // BCrypt, не сырой пароль
        assertThat(stored.contractorId()).isEqualTo(contractorId);
    }

    @Test
    void admin_createsUser_duplicateUsername_returns409() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        String username = "dup-" + suffix();

        assertThat(perform(postWithAuth("/api/users", token, Map.of(
                "username", username, "password", TECH_PASSWORD,
                "fullName", "Первый", "roles", List.of("DISPATCHER")))).getResponse().getStatus())
                .isEqualTo(201);

        var conflict = perform(postWithAuth("/api/users", token, Map.of(
                "username", username, "password", TECH_PASSWORD,
                "fullName", "Второй", "roles", List.of("DISPATCHER"))));

        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(parseBody(conflict).get("detail")).asString().contains("уже существует");
    }

    @Test
    void admin_createsUser_duplicateEmail_returns409() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        String email = "same-" + suffix() + "@storeops.test";

        assertThat(perform(postWithAuth("/api/users", token, Map.of(
                "username", "first-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Первый", "email", email, "roles", List.of("DISPATCHER"))))
                .getResponse().getStatus()).isEqualTo(201);

        // регистр email различается — всё равно 409
        var conflict = perform(postWithAuth("/api/users", token, Map.of(
                "username", "second-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Второй", "email", email.toUpperCase(java.util.Locale.ROOT),
                "roles", List.of("DISPATCHER"))));

        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(parseBody(conflict).get("detail")).asString().contains("email");
    }

    @Test
    void admin_createsUser_emptyRoles_returns400() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(postWithAuth("/api/users", token, Map.of(
                "username", "noroles-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Без Ролей", "roles", List.of())));

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void admin_createsUser_weakPassword_returns400() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(postWithAuth("/api/users", token, Map.of(
                "username", "weak-" + suffix(), "password", "short",
                "fullName", "Короткий Пароль", "roles", List.of("DISPATCHER"))));

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void admin_createsUser_contractorManagerWithoutContractor_returns409() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(postWithAuth("/api/users", token, Map.of(
                "username", "cm-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Менеджер Без Подрядчика",
                "roles", List.of("CONTRACTOR_MANAGER"))));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(parseBody(result).get("detail")).asString().contains("contractorId");
    }

    @Test
    void admin_createsUser_storeDirectorWithoutStore_returns409() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(postWithAuth("/api/users", token, Map.of(
                "username", "sd-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Директор Без Магазина",
                "roles", List.of("STORE_DIRECTOR"))));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(parseBody(result).get("detail")).asString().contains("storeId");
    }

    @Test
    void admin_createsUser_invalidEnumRole_returns400() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(postWithAuth("/api/users", token, Map.of(
                "username", "bad-role-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Плохая Роль", "roles", List.of("SUPERHERO"))));

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void dispatcher_readsUserListAndById_butCannotWrite() throws Exception {
        var admin = seedAdmin();
        String adminToken = tokenOf(admin, ADMIN_PASSWORD);
        var dispatcherNetwork = newNetwork();
        var dispatcher = seedUser("disp-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER),
                dispatcherNetwork, null, null);
        String dispatcherToken = tokenOf(dispatcher, "disp-pass-123");
        var technicianContractor = newContractor();
        var technician = seedUser("tech-r-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, technicianContractor);

        // чтение списка — 200; скоуп по свежим networkId/contractorId: общая
        // Testcontainers-БД копит пользователей других классов, а список
        // пагинирован (default size 20) — unscoped-чтение вымывает сид
        // с первой страницы (issue #57, по образцу a2db32e)
        var ownNetwork = parseBody(perform(get(
                "/api/users?role=DISPATCHER&networkId=" + dispatcherNetwork + "&size=100",
                dispatcherToken)));
        var networkUsernames = usernamesOf(ownNetwork);
        assertThat(networkUsernames).hasSize(1);
        assertThat(networkUsernames.getFirst()).isEqualTo(dispatcher.username());

        var ownContractor = parseBody(perform(get(
                "/api/users?contractorId=" + technicianContractor + "&size=100",
                dispatcherToken)));
        assertThat(usernamesOf(ownContractor))
                .containsExactly(technician.username());

        // чтение по id — 200
        mockMvc.perform(get("/api/users/" + technician.id(), dispatcherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(technician.username()));

        // запись — 403
        assertThat(perform(postWithAuth("/api/users", dispatcherToken, Map.of(
                "username", "x-" + suffix(), "password", TECH_PASSWORD,
                "fullName", "Запрещено", "roles", List.of("DISPATCHER")))).getResponse().getStatus())
                .isEqualTo(403);

        assertThat(perform(patchWithAuth("/api/users/" + technician.id(), dispatcherToken,
                Map.of("isActive", false))).getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void technician_cannotListUsers_403() {
        var technician = seedUser("tech-403-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, newContractor());
        String token = tokenOf(technician, TECH_PASSWORD);

        assertThat(perform(get("/api/users", token)).getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void unauthenticated_cannotListUsers_401() {
        assertThat(perform(get("/api/users", null)).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void admin_getUser_unknownId_returns404() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);

        var result = perform(get("/api/users/" + UUID.randomUUID(), token));

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void admin_patchesUser_profileAndRoles_persistedAndAudited() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var storeId = newStore(newNetwork());
        var director = seedUser("dir-" + suffix(), "dir-pass-123", Set.of(Role.STORE_DIRECTOR),
                null, storeId, null);

        var body = parseBody(perform(patchWithAuth("/api/users/" + director.id(), token, Map.of(
                "fullName", "Директор Обновлённый",
                "phone", "+7 900 123-45-67",
                "roles", List.of("STORE_DIRECTOR", "ADMIN")))));

        assertThat(body.get("fullName")).isEqualTo("Директор Обновлённый");
        assertThat((List<String>) body.get("roles")).containsExactlyInAnyOrder("STORE_DIRECTOR", "ADMIN");

        var stored = users().findById(director.id()).orElseThrow();
        assertThat(stored.fullName()).isEqualTo("Директор Обновлённый");
        assertThat(stored.phone()).isEqualTo("+7 900 123-45-67");
        assertThat(stored.roles()).containsExactlyInAnyOrder(Role.STORE_DIRECTOR, Role.ADMIN);

        // аудит через outbox: user.updated попадает в audit_log после tick
        drainOutboxToAudit();
        assertThat(auditRows("user", director.id().toString(), "user.updated", null)).isNotEmpty();
    }

    @Test
    void admin_patchesUser_password_enablesLoginWithNewPassword() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        String username = "pwd-" + suffix();
        seedUser(username, "old-password-1", Set.of(Role.DISPATCHER), newNetwork(), null, null);
        var user = users().findByUsername(username).orElseThrow();

        var result = perform(patchWithAuth("/api/users/" + user.id(), token,
                Map.of("password", "new-password-2")));

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        // старый пароль больше не работает
        assertThat(perform(post("/auth/login",
                Map.of("username", username, "password", "old-password-1"))).getResponse().getStatus())
                .isEqualTo(401);
        // новый пароль проходит реальный HTTP-логин
        assertThat(perform(post("/auth/login",
                Map.of("username", username, "password", "new-password-2"))).getResponse().getStatus())
                .isEqualTo(200);
    }

    @Test
    void admin_deactivatesUser_subsequentLoginReturns401() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var dispatcher = seedUser("off2-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER),
                newNetwork(), null, null);

        var result = perform(patchWithAuth("/api/users/" + dispatcher.id(), token,
                Map.of("isActive", false)));

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(parseBody(result).get("isActive")).isEqualTo(false);
        assertThat(perform(post("/auth/login",
                Map.of("username", dispatcher.username(), "password", "disp-pass-123")))
                .getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void admin_patchesUser_contractorManagerRequiresContractor_409() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var dispatcher = seedUser("conv-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER),
                newNetwork(), null, null);

        var result = perform(patchWithAuth("/api/users/" + dispatcher.id(), token,
                Map.of("roles", List.of("CONTRACTOR_MANAGER"))));

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void list_filtersByRoleIsActiveAndNetwork() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        var network1 = newNetwork();
        var network2 = newNetwork();
        var contractorId = newContractor();

        seedUser("fd-n1-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER), network1, null, null);
        seedUser("fd-n2-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER), network2, null, null);
        var techActive = seedUser("ft-c-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, contractorId);
        var techInactive = seedUser("fo-c-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, contractorId);
        deactivateDirect(techInactive);

        // role=TECHNICIAN — оба техника (в общей БД есть и чужие техники ops — проверяем своих)
        var byRole = parseBody(perform(get("/api/users?role=TECHNICIAN&size=100", token)));
        assertThat(usernamesOf(byRole)).contains(techActive.username(), techInactive.username());

        // isActive=false — только деактивированные, наш среди них
        var inactive = parseBody(perform(get("/api/users?role=TECHNICIAN&isActive=false&size=100", token)));
        assertThat(usernamesOf(inactive)).contains(techInactive.username()).doesNotContain(techActive.username());
        assertThat(((List<Map<String, Object>>) inactive.get("content")))
                .allSatisfy(row -> assertThat(row.get("isActive")).isEqualTo(false));

        // isActive=true — активные, наш среди них; деактивированного нет
        var active = parseBody(perform(get("/api/users?role=TECHNICIAN&isActive=true&size=100", token)));
        assertThat(usernamesOf(active)).contains(techActive.username()).doesNotContain(techInactive.username());

        // networkId — диспетчер только сети N1
        var byNetwork = parseBody(perform(get("/api/users?role=DISPATCHER&networkId=" + network1 + "&size=100", token)));
        var networkUsernames = usernamesOf(byNetwork);
        assertThat(networkUsernames).hasSize(1);
        assertThat(networkUsernames.getFirst()).startsWith("fd-n1-");

        // contractorId — оба техника подрядчика, независимо от активности
        var byContractor = parseBody(perform(get("/api/users?contractorId=" + contractorId + "&size=100", token)));
        assertThat(usernamesOf(byContractor)).containsExactlyInAnyOrder(
                techActive.username(), techInactive.username());
    }

    @Test
    void contractorManager_readsOnlyOwnUsers_foreignFilterOverridden() {
        // W6 (решение владельца 2026-11-21): подрядчику нужен справочник своих техников
        // для assign/reassign; чужой фильтр подменяется своим (contractor scope wins)
        var admin = seedAdmin();
        String adminToken = tokenOf(admin, ADMIN_PASSWORD);
        var ownContractor = newContractor();
        var foreignContractor = newContractor();

        var ownTech = seedUser("cm-own-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, ownContractor);
        var foreignTech = seedUser("cm-foreign-" + suffix(), TECH_PASSWORD, Set.of(Role.TECHNICIAN),
                null, null, foreignContractor);
        var cm = seedUser("cmanager-" + suffix(), "cm-pass-123", Set.of(Role.CONTRACTOR_MANAGER),
                null, null, ownContractor);
        String cmToken = tokenOf(cm, "cm-pass-123");

        // без фильтра — только пользователи своего подрядчика (не диспетчеры, не чужие)
        var own = parseBody(perform(get("/api/users?size=100", cmToken)));
        var ownNames = usernamesOf(own);
        assertThat(ownNames).contains(ownTech.username()).doesNotContain(foreignTech.username());
        assertThat(((List<Map<String, Object>>) own.get("content")))
                .allSatisfy(row -> assertThat(row.get("contractorId")).isEqualTo(ownContractor.toString()));

        // чужой contractorId в фильтре — подменяется своим: снова свои, а не пусто и не чужие
        var forced = parseBody(perform(get("/api/users?contractorId=" + foreignContractor + "&size=100", cmToken)));
        assertThat(usernamesOf(forced)).contains(ownTech.username()).doesNotContain(foreignTech.username());

        // каскад W6: role=TECHNICIAN&contractorId=свой — список техников для назначения
        var technicians = parseBody(perform(get("/api/users?role=TECHNICIAN&size=100", cmToken)));
        assertThat(usernamesOf(technicians)).contains(ownTech.username());

        // админ по-прежнему видит всех (и своих, и чужих подрядчиков)
        var adminList = parseBody(perform(get("/api/users?size=100", adminToken)));
        assertThat(usernamesOf(adminList)).contains(ownTech.username(), foreignTech.username());
    }

    @Test
    void list_pagination_returnsPageEnvelope() {
        var admin = seedAdmin();
        String token = tokenOf(admin, ADMIN_PASSWORD);
        for (int i = 0; i < 3; i++) {
            seedUser("page-" + i + "-" + suffix(), "disp-pass-123", Set.of(Role.DISPATCHER),
                    newNetwork(), null, null);
        }

        var page0 = parseBody(perform(get("/api/users?role=DISPATCHER&size=2&sort=username:asc", token)));

        assertThat((List<Object>) page0.get("content")).hasSize(2);
        assertThat((Integer) page0.get("size")).isEqualTo(2);
        assertThat(((Number) page0.get("totalElements")).longValue()).isGreaterThanOrEqualTo(3);
        assertThat((Integer) page0.get("totalPages")).isGreaterThanOrEqualTo(2);

        var usernames = ((List<Map<String, Object>>) page0.get("content")).stream()
                .map(item -> (String) item.get("username")).toList();
        assertThat(usernames).isSorted();
    }

    private void deactivateDirect(User user) {
        var record = users().findById(user.id()).orElseThrow();
        record.isActive(false);
        users().save(record);
    }

    @SuppressWarnings("unchecked")
    private List<String> usernamesOf(Map<String, Object> pageBody) {
        return ((List<Map<String, Object>>) pageBody.get("content")).stream()
                .map(item -> (String) item.get("username"))
                .toList();
    }

    // --- authed helpers --------------------------------------------------

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postWithAuth(
            String url, String token, Object body) {
        var request = post(url, body);
        request.header("Authorization", "Bearer " + token);
        return request;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchWithAuth(
            String url, String token, Object body) {
        var request = patch(url, body);
        request.header("Authorization", "Bearer " + token);
        return request;
    }
}
