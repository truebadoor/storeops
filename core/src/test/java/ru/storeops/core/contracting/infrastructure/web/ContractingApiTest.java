package ru.storeops.core.contracting.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import tools.jackson.databind.ObjectMapper;

/**
 * E2E contracting: API → service → DB. Дубликаты (ИНН, (networkId, number), code → 409),
 * правила договора (активация требует зону, расторжение, идемпотентность), RBAC
 * (ADMIN пишет; CONTRACTOR_MANAGER видит только своего подрядчика и его договоры).
 */
@AutoConfigureMockMvc
class ContractingApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenAdapter tokenAdapter;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;

    // ---------- helpers ----------

    private String adminToken() {
        return token(Set.of(Role.ADMIN), null, null);
    }

    private String dispatcherToken() {
        return token(Set.of(Role.DISPATCHER), null, null);
    }

    private String contractorManagerToken(UUID contractorId) {
        return token(Set.of(Role.CONTRACTOR_MANAGER), null, contractorId);
    }

    private String networkManagerToken(UUID networkId) {
        return token(Set.of(Role.NETWORK_MANAGER), networkId, null);
    }

    private String token(Set<Role> roles, UUID networkId, UUID contractorId) {
        return tokenAdapter.issue(new CurrentUser(UUID.randomUUID(),
                "user-" + UUID.randomUUID().toString().substring(0, 8), "Тестовый пользователь",
                roles, networkId, null, contractorId));
    }

    private String uniq(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String postJson(String url, String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getContentAsString();
    }

    private UUID createContractor(String token, String name, String inn) throws Exception {
        String innJson = inn == null ? "null" : "\"%s\"".formatted(inn);
        String response = postJson("/api/contractors", token,
                "{\"name\":\"%s\",\"inn\":%s,\"phone\":\"+7 495 000-11-22\",\"email\":\"a@b.ru\","
                        .formatted(name, innJson) + "\"contactPerson\":\"Иванов И.\"}");
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createNetwork() throws Exception {
        String code = uniq("net");
        String response = postJson("/api/networks", adminToken(),
                "{\"code\":\"%s\",\"name\":\"Сеть %s\"}".formatted(code, code));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createZone(String name) throws Exception {
        String response = postJson("/api/service-zones", adminToken(),
                "{\"name\":\"%s\"}".formatted(name));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    /** Срок действия «в будущем» относительно фиксированных тестовых часов (2026-11-09). */
    private static final String VALID_UNTIL = "2027-12-31";

    private UUID createContract(UUID contractorId, UUID networkId, String number, String zoneIdsJson) throws Exception {
        String response = postJson("/api/contracts", adminToken(),
                "{\"contractorId\":\"%s\",\"networkId\":\"%s\",\"number\":\"%s\",\"validFrom\":\"2026-01-01\","
                        .formatted(contractorId, networkId, number)
                        + "\"validUntil\":\"%s\",\"zoneIds\":%s}".formatted(VALID_UNTIL, zoneIdsJson));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private String contractBody(UUID contractorId, UUID networkId, String number, String zoneIdsJson) {
        return "{\"contractorId\":\"%s\",\"networkId\":\"%s\",\"number\":\"%s\",\"validFrom\":\"2026-01-01\","
                .formatted(contractorId, networkId, number)
                + "\"validUntil\":\"%s\",\"zoneIds\":%s}".formatted(VALID_UNTIL, zoneIdsJson);
    }

    /**
     * ППР-план пишет created_by — FK на app_user, поэтому токену нужен реальный
     * пользователь БД (случайные id токенов нарушают FK → 409). Сид-пользователи
     * не подходят: IdentityTestCleanup вычищает непривязанных — в полном прогоне
     * сид-админа может уже не быть.
     */
    private UUID createDbUser(String prefix) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app_user (id, username, password_hash, full_name, is_active) "
                        + "VALUES (?, ?, 'x', 'Тестовый пользователь', true)",
                id, prefix + "-" + id.toString().substring(0, 8));
        return id;
    }

    private String tokenFor(UUID userId, Set<Role> roles) {
        return tokenAdapter.issue(new CurrentUser(userId, "user-" + userId, "Тестовый пользователь",
                roles, null, null, null));
    }

    private UUID createSlaPolicy(String token, String code) throws Exception {
        String response = postJson("/api/sla-policies", token,
                "{\"code\":\"%s\",\"name\":\"Политика %s\",\"priority\":\"HIGH\","
                        .formatted(code, code)
                        + "\"reactionMinutes\":30,\"arrivalMinutes\":90,\"resolutionMinutes\":360}");
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createPmPlan(String token, UUID networkId, UUID slaPolicyId, String name) throws Exception {
        String slaJson = slaPolicyId == null ? "null" : "\"%s\"".formatted(slaPolicyId);
        String response = postJson("/api/pm-plans", token,
                "{\"networkId\":\"%s\",\"name\":\"%s\",\"kind\":\"MONTHLY\",\"durationHours\":2,"
                        .formatted(networkId, name)
                        + "\"slaPolicyId\":%s}".formatted(slaJson));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    /** Статус POST-запроса без разбора тела (для 403/404-веток архивации). */
    private int postStatus(String url, String token) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        return result.getResponse().getStatus();
    }

    // ---------- contractors ----------

    @Test
    void createContractor_adminCreatesDuplicateInnConflicts() throws Exception {
        String admin = adminToken();
        String inn = "77" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 8);

        mockMvc.perform(post("/api/contractors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ООО «Холод»\",\"inn\":\"%s\"}".formatted(inn)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/contractors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ООО «Дубль»\",\"inn\":\"%s\"}".formatted(inn)))
                .andExpect(status().isConflict());
    }

    @Test
    void createContractor_networkManagerForbidden() throws Exception {
        mockMvc.perform(post("/api/contractors")
                        .header("Authorization", "Bearer " + networkManagerToken(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ООО «Нет прав»\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void createContractor_badInnFormatReturns400() throws Exception {
        mockMvc.perform(post("/api/contractors")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ООО\",\"inn\":\"12AB\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getContractor_contractorManagerSeesOnlyOwn() throws Exception {
        String admin = adminToken();
        UUID own = createContractor(admin, uniq("ООО Своё"), null);
        UUID other = createContractor(admin, uniq("ООО Чужое"), null);
        String manager = contractorManagerToken(own);

        // свой — 200
        mockMvc.perform(get("/api/contractors/{id}", own)
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(own.toString()));

        // чужой — 404 (вне скоупа)
        mockMvc.perform(get("/api/contractors/{id}", other)
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isNotFound());

        // список — только свой
        mockMvc.perform(get("/api/contractors")
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(own.toString()));
    }

    @Test
    void patchContractor_adminUpdates() throws Exception {
        String admin = adminToken();
        UUID id = createContractor(admin, uniq("ООО"), null);

        mockMvc.perform(patch("/api/contractors/{id}", id)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ООО «Обновлённое»\",\"contactPerson\":\"Петров П.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("ООО «Обновлённое»"))
                .andExpect(jsonPath("$.contactPerson").value("Петров П."));
    }

    @Test
    void archiveContractor_withActiveContractsConflicts_thenAfterTerminateSucceeds() throws Exception {
        String admin = adminToken();
        String name = uniq("ООО");
        UUID contractor = createContractor(admin, name, null);
        UUID network = createNetwork();
        UUID zone = createZone(uniq("Зона"));
        createContract(contractor, network, uniq("Д-"), "[\"%s\"]".formatted(zone));

        // есть договор → 409; detail — имя подрядчика + согласованный счётчик (issue #134)
        MvcResult conflict = mockMvc.perform(post("/api/contractors/{id}/archive", contractor)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict())
                .andReturn();
        assertThat(objectMapper.readTree(conflict.getResponse().getContentAsString()).get("detail").asString())
                .isEqualTo("%s: 1 незавершённый договор — архивация невозможна".formatted(name));

        // расторгаем все договоры подрядчика — архивация проходит
        mockMvc.perform(post("/api/contracts/{id}/terminate", findSingleContractId(contractor))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));

        mockMvc.perform(post("/api/contractors/{id}/archive", contractor)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация идемпотентна
        mockMvc.perform(post("/api/contractors/{id}/archive", contractor)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());

        // договор с архивированным подрядчиком оформить нельзя → 409
        mockMvc.perform(post("/api/contracts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractBody(contractor, network, uniq("Д-"), "[]")))
                .andExpect(status().isConflict());
    }

    private UUID findSingleContractId(UUID contractorId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/contracts")
                        .header("Authorization", "Bearer " + adminToken())
                        .param("contractorId", contractorId.toString()))
                .andExpect(status().isOk())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("content").get(0).get("id").asString());
    }

    // ---------- contracts ----------

    @Test
    void createContract_duplicateNetworkNumberConflicts409() throws Exception {
        String admin = adminToken();
        UUID contractor = createContractor(admin, uniq("ООО"), null);
        UUID network = createNetwork();
        String number = uniq("Д-");
        createContract(contractor, network, number, "[]");

        mockMvc.perform(post("/api/contracts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractBody(contractor, network, number, "[]")))
                .andExpect(status().isConflict());
    }

    @Test
    void createContract_validUntilBeforeValidFromConflicts409() throws Exception {
        String admin = adminToken();
        UUID contractor = createContractor(admin, uniq("ООО"), null);
        UUID network = createNetwork();

        mockMvc.perform(post("/api/contracts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contractorId\":\"%s\",\"networkId\":\"%s\",\"number\":\"%s\","
                                .formatted(contractor, network, uniq("Д-"))
                                + "\"validFrom\":\"2026-06-01\",\"validUntil\":\"2026-01-01\",\"zoneIds\":[]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void activateContract_requiresAtLeastOneZone409_thenZonesReplaceActivates() throws Exception {
        String admin = adminToken();
        UUID contractor = createContractor(admin, uniq("ООО"), null);
        UUID network = createNetwork();
        UUID contract = createContract(contractor, network, uniq("Д-"), "[]");

        // активация без зон → 409
        mockMvc.perform(post("/api/contracts/{id}/activate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // заменяем зоны
        UUID zone1 = createZone(uniq("Зона"));
        UUID zone2 = createZone(uniq("Зона"));
        mockMvc.perform(put("/api/contracts/{id}/zones", contract)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zoneIds\":[\"%s\",\"%s\"]}".formatted(zone1, zone2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneIds.length()").value(2));

        // активация проходит
        mockMvc.perform(post("/api/contracts/{id}/activate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // повторная активация → 409
        mockMvc.perform(post("/api/contracts/{id}/activate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void activateContract_expiredValidityConflicts409() throws Exception {
        String admin = adminToken();
        UUID contractor = createContractor(admin, uniq("ООО"), null);
        UUID network = createNetwork();
        UUID zone = createZone(uniq("Зона"));
        // договор, срок которого уже истёк (сегодня = 2026-11-09 по фиксированным часам)
        MvcResult result = mockMvc.perform(post("/api/contracts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contractorId\":\"%s\",\"networkId\":\"%s\",\"number\":\"%s\","
                                .formatted(contractor, network, uniq("Д-"))
                                + "\"validFrom\":\"2026-01-01\",\"validUntil\":\"2026-06-01\",\"zoneIds\":[\"%s\"]}"
                                .formatted(zone)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID contract = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asString());

        mockMvc.perform(post("/api/contracts/{id}/activate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void terminateContract_isIdempotent() throws Exception {
        String admin = adminToken();
        UUID contractor = createContractor(admin, uniq("ООО"), null);
        UUID network = createNetwork();
        UUID contract = createContract(contractor, network, uniq("Д-"), "[]");

        mockMvc.perform(post("/api/contracts/{id}/terminate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));

        mockMvc.perform(post("/api/contracts/{id}/terminate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));
    }

    @Test
    void contractList_filtersAndContractorScope() throws Exception {
        String admin = adminToken();
        UUID contractorA = createContractor(admin, uniq("ООО А"), null);
        UUID contractorB = createContractor(admin, uniq("ООО Б"), null);
        UUID network1 = createNetwork();
        UUID network2 = createNetwork();
        UUID contractA = createContract(contractorA, network1, uniq("Д-"), "[]");
        createContract(contractorB, network2, uniq("Д-"), "[]");

        // фильтр по сети
        mockMvc.perform(get("/api/contracts")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("networkId", network1.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contractA.toString()));

        // фильтр по статусу
        mockMvc.perform(get("/api/contracts")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("status", "DRAFT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").isNumber());

        // скоуп подрядчика: CONTRACTOR_MANAGER видит только свои договоры,
        // даже если просит чужой contractorId
        String managerA = contractorManagerToken(contractorA);
        mockMvc.perform(get("/api/contracts")
                        .header("Authorization", "Bearer " + managerA)
                        .param("contractorId", contractorB.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contractA.toString()));

        // чужой договор по id → 404
        UUID contractB = findSingleContractId(contractorB);
        mockMvc.perform(get("/api/contracts/{id}", contractB)
                        .header("Authorization", "Bearer " + managerA))
                .andExpect(status().isNotFound());
    }

    @Test
    void contractWrite_requiresAdmin() throws Exception {
        UUID contractor = createContractor(adminToken(), uniq("ООО"), null);
        UUID network = createNetwork();

        // DISPATCHER не может создать договор
        mockMvc.perform(post("/api/contracts")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractBody(contractor, network, uniq("Д-"), "[]")))
                .andExpect(status().isForbidden());

        // NETWORK_MANAGER не может активировать несуществующий (сначала 403 из-за роли)
        mockMvc.perform(post("/api/contracts/{id}/activate", UUID.randomUUID())
                        .header("Authorization", "Bearer " + networkManagerToken(network)))
                .andExpect(status().isForbidden());
    }

    @Test
    void contractorList_filterByNetworkThroughActiveContracts() throws Exception {
        String admin = adminToken();
        UUID contractorWithActive = createContractor(admin, uniq("ООО Актив"), null);
        UUID contractorWithDraft = createContractor(admin, uniq("ООО Черновик"), null);
        UUID network = createNetwork();
        UUID zone = createZone(uniq("Зона"));

        UUID contract = createContract(contractorWithActive, network, uniq("Д-"), "[\"%s\"]".formatted(zone));
        mockMvc.perform(post("/api/contracts/{id}/activate", contract)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
        createContract(contractorWithDraft, network, uniq("Д-"), "[\"%s\"]".formatted(zone));

        // фильтр по сети: только подрядчики с АКТИВНЫМ договором в сети
        mockMvc.perform(get("/api/contractors")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("networkId", network.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contractorWithActive.toString()));

        // фильтр по зоне через активный договор
        mockMvc.perform(get("/api/contractors")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("zoneId", zone.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contractorWithActive.toString()));
    }

    // ---------- sla policies ----------

    @Test
    void createSlaPolicy_duplicateCodeConflicts409() throws Exception {
        String admin = adminToken();
        String code = uniq("SLA");

        mockMvc.perform(post("/api/sla-policies")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Критичный\",\"priority\":\"CRITICAL\","
                                .formatted(code)
                                + "\"reactionMinutes\":15,\"arrivalMinutes\":60,\"resolutionMinutes\":240}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reactionMinutes").value(15));

        mockMvc.perform(post("/api/sla-policies")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Дубль\",\"priority\":\"HIGH\","
                                .formatted(code)
                                + "\"reactionMinutes\":30,\"arrivalMinutes\":90,\"resolutionMinutes\":360}"))
                .andExpect(status().isConflict());
    }

    @Test
    void createSlaPolicy_zeroMinutesRejected400() throws Exception {
        mockMvc.perform(post("/api/sla-policies")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Плохая\",\"priority\":\"HIGH\","
                                .formatted(uniq("SLA"))
                                + "\"reactionMinutes\":0,\"arrivalMinutes\":60,\"resolutionMinutes\":240}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void slaPolicyWrite_requiresAdmin() throws Exception {
        mockMvc.perform(post("/api/sla-policies")
                        .header("Authorization", "Bearer " + contractorManagerToken(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Политика\",\"priority\":\"LOW\","
                                .formatted(uniq("SLA"))
                                + "\"reactionMinutes\":120,\"arrivalMinutes\":240,\"resolutionMinutes\":480}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void slaPolicyList_filterByPriority() throws Exception {
        String admin = adminToken();
        mockMvc.perform(post("/api/sla-policies")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Низкий\",\"priority\":\"LOW\","
                                .formatted(uniq("SLA"))
                                + "\"reactionMinutes\":120,\"arrivalMinutes\":240,\"resolutionMinutes\":480}"))
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(get("/api/sla-policies")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("priority", "LOW"))
                .andExpect(status().isOk())
                .andReturn();
        var content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
        for (var item : content) {
            assertThat(item.get("priority").asString()).isEqualTo("LOW");
        }
    }

    @Test
    void slaPolicyRead_openToDispatcher() throws Exception {
        mockMvc.perform(get("/api/sla-policies")
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk());
    }

    // ---------- W3-1: архивация SLA-политик ----------

    @Test
    void archiveSlaPolicy_withActivePmPlanConflicts_thenUnusedSucceedsIdempotently() throws Exception {
        String admin = adminToken();

        // политика, на которую ссылается активный ППР-план → 409
        UUID usedPolicy = createSlaPolicy(admin, uniq("SLA"));
        createPmPlan(tokenFor(createDbUser("pm-author"), Set.of(Role.ADMIN)),
                createNetwork(), usedPolicy, uniq("План"));
        mockMvc.perform(post("/api/sla-policies/{id}/archive", usedPolicy)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // политика без ссылок → 200 ARCHIVED
        UUID freePolicy = createSlaPolicy(admin, uniq("SLA"));
        mockMvc.perform(post("/api/sla-policies/{id}/archive", freePolicy)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация идемпотентна
        mockMvc.perform(post("/api/sla-policies/{id}/archive", freePolicy)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void archiveSlaPolicy_missingReturns404() throws Exception {
        assertThat(postStatus("/api/sla-policies/%s/archive".formatted(UUID.randomUUID()),
                adminToken())).isEqualTo(404);
    }

    @Test
    void archiveSlaPolicy_writeRequiresAdmin() throws Exception {
        UUID policy = createSlaPolicy(adminToken(), uniq("SLA"));
        String url = "/api/sla-policies/%s/archive".formatted(policy);

        assertThat(postStatus(url, contractorManagerToken(UUID.randomUUID()))).isEqualTo(403);
        assertThat(postStatus(url, networkManagerToken(UUID.randomUUID()))).isEqualTo(403);
    }
}
