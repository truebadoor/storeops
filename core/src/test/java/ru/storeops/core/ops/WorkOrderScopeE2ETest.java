package ru.storeops.core.ops;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.ops.support.OpsE2eBase;

/**
 * E2E скоупа инициатора (#288): наряд/план/инцидент вне сети или магазина инициатора
 * не существует (404, как в чтении). Проверяются команды над нарядом (assign, reassign,
 * cancel, close), history, create, generate плана и каскадная отмена инцидента.
 */
@AutoConfigureMockMvc
class WorkOrderScopeE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    UUID betaNetworkId;
    UUID betaStoreId;
    UUID alphaDispatcherId;

    @BeforeEach
    void setUpScopes() {
        resetOpsWorld();
        seedBetaWorld();
    }

    // ==================== команды над нарядом: скоуп сети ====================

    @Test
    void assign_byNetworkScopedDispatcherOnForeignNetworkOrder404() throws Exception {
        UUID woBeta = createIncidentWorkOrder(betaStoreId);

        mockMvc.perform(post("/api/work-orders/{id}/assign", woBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void assign_byNetworkScopedDispatcherOnOwnNetworkOrder() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());

        mockMvc.perform(post("/api/work-orders/{id}/assign", woAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void assign_byUnscopedDispatcherOnForeignNetworkOrder_stillWorks() throws Exception {
        // диспетчер без привязки — как раньше (#288)
        UUID woBeta = createIncidentWorkOrder(betaStoreId);

        mockMvc.perform(post("/api/work-orders/{id}/assign", woBeta)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void reassign_byNetworkScopedDispatcherOnForeignNetworkOrder404() throws Exception {
        UUID woBeta = createIncidentWorkOrder(betaStoreId);
        assignViaApi(woBeta, dispatcherToken());

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void reassign_byNetworkScopedDispatcherOnOwnNetworkOrder() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, alphaDispatcherToken());

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicianId").value(d.techOtherId().toString()));
    }

    @Test
    void cancel_byNetworkScopedDispatcherOnForeignNetworkOrder404() throws Exception {
        UUID woBeta = createIncidentWorkOrder(betaStoreId);

        mockMvc.perform(post("/api/work-orders/{id}/cancel", woBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "дубль"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void cancel_byNetworkScopedDispatcherOnOwnNetworkOrder() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());

        mockMvc.perform(post("/api/work-orders/{id}/cancel", woAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "дубль"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void close_byNetworkScopedDispatcherOnForeignNetworkOrder404() throws Exception {
        // скоуп проверяется раньше перехода: чужой наряд — 404, а не 409 «не в ACCEPTED»
        UUID woBeta = createIncidentWorkOrder(betaStoreId);
        assignViaApi(woBeta, dispatcherToken());

        mockMvc.perform(post("/api/work-orders/{id}/close", woBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void close_byNetworkScopedDispatcherOnOwnNetworkOrderNotAccepted409() throws Exception {
        // свой наряд — как раньше: скоуп пройден, дальше доменное правило (не в ACCEPTED → 409)
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, alphaDispatcherToken());

        mockMvc.perform(post("/api/work-orders/{id}/close", woAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isConflict());
    }

    // ==================== history: скоуп сети и подрядчика ====================

    @Test
    void history_byNetworkScopedDispatcherOnForeignNetworkOrder404() throws Exception {
        UUID woBeta = createIncidentWorkOrder(betaStoreId);

        mockMvc.perform(get("/api/work-orders/{id}/history", woBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void history_byUnscopedDispatcher_stillWorks() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());

        mockMvc.perform(get("/api/work-orders/{id}/history", woAlpha)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void history_byTechnicianOfForeignContractor404() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, dispatcherToken()); // наряд подрядчика X

        mockMvc.perform(get("/api/work-orders/{id}/history", woAlpha)
                        .header("Authorization", "Bearer " + techYToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void history_byTechnicianOfOwnContractor() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, dispatcherToken());

        mockMvc.perform(get("/api/work-orders/{id}/history", woAlpha)
                        .header("Authorization", "Bearer " + tech1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void history_byManagerOfForeignContractor404() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, dispatcherToken());

        mockMvc.perform(get("/api/work-orders/{id}/history", woAlpha)
                        .header("Authorization", "Bearer " + managerYToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void history_byManagerOfOwnContractor() throws Exception {
        UUID woAlpha = createIncidentWorkOrder(d.store1Id());
        assignViaApi(woAlpha, dispatcherToken());

        mockMvc.perform(get("/api/work-orders/{id}/history", woAlpha)
                        .header("Authorization", "Bearer " + managerXToken()))
                .andExpect(status().isOk());
    }

    // ==================== create: сеть/магазин создаваемого наряда ====================

    @Test
    void create_incidentOriginOutsideNetworkScope404() throws Exception {
        UUID betaIncidentId = insertIncidentWithoutWorkOrder(betaStoreId);

        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", betaStoreId.toString(),
                                "origin", "INCIDENT",
                                "incidentId", betaIncidentId.toString(),
                                "title", "наряд по чужому инциденту",
                                "priority", "MEDIUM"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void create_incidentOriginInsideNetworkScope() throws Exception {
        UUID alphaIncidentId = insertIncidentWithoutWorkOrder(d.store1Id());

        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store1Id().toString(),
                                "origin", "INCIDENT",
                                "incidentId", alphaIncidentId.toString(),
                                "title", "наряд по своему инциденту",
                                "priority", "MEDIUM"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"));
    }

    @Test
    void create_pmOriginOutsideNetworkScope404() throws Exception {
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", betaStoreId.toString(),
                                "origin", "PM",
                                "pmPlanId", planBeta.toString(),
                                "title", "наряд по чужому плану",
                                "priority", "MEDIUM"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void create_pmOriginInsideNetworkScope() throws Exception {
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store1Id().toString(),
                                "origin", "PM",
                                "pmPlanId", planAlpha.toString(),
                                "title", "наряд по своему плану",
                                "priority", "MEDIUM"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.origin").value("PM"));
    }

    // ==================== generate плана ППР: скоуп сети ====================

    @Test
    void generate_planOfForeignNetwork404() throws Exception {
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(post("/api/pm-plans/{id}/generate", planBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeIds", java.util.List.of(betaStoreId.toString())))))
                .andExpect(status().isNotFound());
    }

    @Test
    void generate_planOfOwnNetwork() throws Exception {
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(post("/api/pm-plans/{id}/generate", planAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeIds", java.util.List.of(d.store1Id().toString())))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].pmPlanId").value(planAlpha.toString()));
    }

    // ==================== отмена инцидента: скоуп сети ====================

    @Test
    void incidentCancel_byNetworkScopedDispatcherOnForeignIncident404() throws Exception {
        MvcResult beta = createIncident(betaStoreId);
        UUID betaIncidentId = UUID.fromString((String) readJson(beta).get("id"));

        mockMvc.perform(post("/api/incidents/{id}/cancel", betaIncidentId)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "ложная тревога"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void incidentCancel_byNetworkScopedDispatcherOnOwnIncident() throws Exception {
        MvcResult alpha = createIncident(d.store1Id());
        UUID alphaIncidentId = UUID.fromString((String) readJson(alpha).get("id"));

        mockMvc.perform(post("/api/incidents/{id}/cancel", alphaIncidentId)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "ложная тревога"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // ============================ helpers ============================

    /** Сеть «Бета»: второй контур вне скоупа сеемой сети («Альфа» = d.networkId). */
    private void seedBetaWorld() {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        betaNetworkId = UUID.randomUUID();
        betaStoreId = UUID.randomUUID();
        alphaDispatcherId = UUID.randomUUID();
        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)",
                betaNetworkId, "bnet-" + uid, "Сеть Бета " + uid);
        jdbc.update("INSERT INTO store (id, network_id, service_zone_id, code, name, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                betaStoreId, betaNetworkId, d.zoneId(), "bs-" + uid, "Магазин Бета " + uid);
        stores.add(new StoreSnapshot(betaStoreId, betaNetworkId, "bs-" + uid,
                "Магазин Бета " + uid, "ACTIVE", null, null, "Europe/Moscow"));
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'test-hash', 'Диспетчер Альфа', ?, null, null, true)
                """, alphaDispatcherId, "disp-alpha-" + uid, d.networkId());
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)",
                alphaDispatcherId, Role.DISPATCHER.name());
        // договор X покрывает и магазин Беты — негативные кейсы доходят именно до скоупа,
        // а не отсекаются проверкой зоны договора
        contracts.cover(d.contractorXId(), betaStoreId);
    }

    /** Диспетчер с привязкой к своей (сеемой) сети «Альфа»; пользователь в БД —
     *  команды пишут actor_user_id/created_by с FK на app_user. */
    private String alphaDispatcherToken() {
        return token(alphaDispatcherId, "disp-alpha-" + alphaDispatcherId,
                Set.of(Role.DISPATCHER), d.networkId(), null, null);
    }

    private void assignViaApi(UUID workOrderId, String authToken) throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", workOrderId)
                        .header("Authorization", "Bearer " + authToken)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk());
    }

    private MvcResult createIncident(UUID storeId) throws Exception {
        return mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", storeId.toString(),
                                "category", "течь",
                                "priority", "MEDIUM",
                                "description", "Течёт хладагент"))))
                .andExpect(status().isCreated())
                .andReturn();
    }

    /** Авто-инцидент сенсора без наряда — именно под ручное создание наряда origin=INCIDENT. */
    private UUID insertIncidentWithoutWorkOrder(UUID storeId) {
        UUID incidentId = UUID.randomUUID();
        UUID networkId = storeId.equals(betaStoreId) ? betaNetworkId : d.networkId();
        jdbc.update("""
                INSERT INTO incident (id, network_id, store_id, source, category, priority,
                                      description, status, registered_by, registered_at)
                VALUES (?, ?, ?, 'TELEMETRY', 'температура вне диапазона', 'MEDIUM',
                        'Авто-инцидент сенсора', 'REGISTERED', NULL, ?)
                """, incidentId, networkId, storeId,
                java.sql.Timestamp.from(java.time.Instant.parse("2026-11-09T10:00:00Z")));
        return incidentId;
    }

    private UUID createIncidentWorkOrder(UUID storeId) throws Exception {
        return UUID.fromString((String) readJson(createIncident(storeId)).get("workOrderId"));
    }

    private UUID createPlan(UUID networkId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/pm-plans")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "networkId", networkId.toString(),
                                "name", "ППР холодильники " + networkId,
                                "kind", "MONTHLY",
                                "durationHours", 2,
                                "slaPolicyId", d.slaPolicyId().toString(),
                                "nextDueAt", "2026-12-09T10:00:00Z"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString((String) readJson(result).get("id"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readJson(MvcResult result) throws java.io.UnsupportedEncodingException {
        return objectMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    }
}
