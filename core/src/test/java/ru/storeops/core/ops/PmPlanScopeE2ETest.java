package ru.storeops.core.ops;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import ru.storeops.core.ops.support.OpsE2eBase;
import ru.storeops.core.shared.domain.Role;

/**
 * E2E скоупа инициатора на операциях с ППР-планом (#296): план вне сети инициатора
 * не существует (404, как в чтении нарядов). Проверяются get, update (в т.ч. попытка
 * подменить сеть плана в теле), archive; generate покрыт в WorkOrderScopeE2ETest (#288).
 */
@AutoConfigureMockMvc
class PmPlanScopeE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    UUID betaNetworkId;
    UUID alphaDispatcherId;

    @BeforeEach
    void setUpScopes() {
        resetOpsWorld();
        seedBetaWorld();
    }

    // ==================== get: скоуп сети ====================

    @Test
    void get_byNetworkScopedDispatcherOnForeignNetworkPlan404() throws Exception {
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(get("/api/pm-plans/{id}", planBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void get_byNetworkScopedDispatcherOnOwnNetworkPlan() throws Exception {
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(get("/api/pm-plans/{id}", planAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(planAlpha.toString()))
                .andExpect(jsonPath("$.networkId").value(d.networkId().toString()));
    }

    @Test
    void get_byUnscopedDispatcherOnForeignNetworkPlan_stillWorks() throws Exception {
        // диспетчер без привязки — как раньше (#296)
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(get("/api/pm-plans/{id}", planBeta)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(planBeta.toString()));
    }

    // ==================== update: скоуп сети и сеть в теле ====================

    @Test
    void update_byNetworkScopedDispatcherOnForeignNetworkPlan404() throws Exception {
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(patch("/api/pm-plans/{id}", planBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(updateBody(betaNetworkId))))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_byNetworkScopedDispatcherOnOwnNetworkPlan() throws Exception {
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(patch("/api/pm-plans/{id}", planAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(updateBody(d.networkId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("ППР обновлённые холодильники"));
    }

    @Test
    void update_byNetworkScopedDispatcherWithForeignNetworkIdInBody404() throws Exception {
        // сеть плана в теле ≠ сеть инициатора — 404, как за чужой план (#296)
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(patch("/api/pm-plans/{id}", planAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(updateBody(betaNetworkId))))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_byUnscopedDispatcher_stillWorks() throws Exception {
        // диспетчер без привязки — как раньше (#296)
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(patch("/api/pm-plans/{id}", planBeta)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(updateBody(betaNetworkId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("ППР обновлённые холодильники"));
    }

    // ==================== archive: скоуп сети ====================

    @Test
    void archive_byNetworkScopedDispatcherOnForeignNetworkPlan404() throws Exception {
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(post("/api/pm-plans/{id}/archive", planBeta)
                        .header("Authorization", "Bearer " + alphaDispatcherToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void archive_byNetworkScopedDispatcherOnOwnNetworkPlan() throws Exception {
        UUID planAlpha = createPlan(d.networkId());

        mockMvc.perform(post("/api/pm-plans/{id}/archive", planAlpha)
                        .header("Authorization", "Bearer " + alphaDispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void archive_byUnscopedDispatcherOnForeignNetworkPlan_stillWorks() throws Exception {
        // диспетчер без привязки — как раньше (#296)
        UUID planBeta = createPlan(betaNetworkId);

        mockMvc.perform(post("/api/pm-plans/{id}/archive", planBeta)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
    }

    // ============================ helpers ============================

    /** Сеть «Бета»: второй контур вне скоупа сеемой сети («Альфа» = d.networkId).
     *  Магазины не нужны — план и его команды работают только с сетью. */
    private void seedBetaWorld() {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        betaNetworkId = UUID.randomUUID();
        alphaDispatcherId = UUID.randomUUID();
        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)",
                betaNetworkId, "bnet-" + uid, "Сеть Бета " + uid);
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'test-hash', 'Диспетчер Альфа', ?, null, null, true)
                """, alphaDispatcherId, "disp-alpha-" + uid, d.networkId());
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)",
                alphaDispatcherId, Role.DISPATCHER.name());
    }

    /** Диспетчер с привязкой к своей (сеемой) сети «Альфа»; пользователь в БД —
     *  команды пишут actor_user_id/created_by с FK на app_user. */
    private String alphaDispatcherToken() {
        return token(alphaDispatcherId, "disp-alpha-" + alphaDispatcherId,
                Set.of(Role.DISPATCHER), d.networkId(), null, null);
    }

    /** Тело PATCH: networkId обязателен и всегда присутствует. */
    private Map<String, Object> updateBody(UUID networkId) {
        return Map.of(
                "networkId", networkId.toString(),
                "name", "ППР обновлённые холодильники",
                "kind", "MONTHLY",
                "durationHours", 3,
                "slaPolicyId", d.slaPolicyId().toString());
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
        return UUID.fromString((String) objectMapper.readValue(
                result.getResponse().getContentAsString(), Map.class).get("id"));
    }
}
