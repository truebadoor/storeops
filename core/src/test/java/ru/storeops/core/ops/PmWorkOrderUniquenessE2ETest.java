package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.ops.support.OpsE2eBase;

/**
 * E2E правила «один активный наряд на пару (план ППР, магазин)» (#294): ручное
 * создание origin=PM при активном наряде пары — 409 без создания наряда; generate
 * устойчив к дублям «старых данных» в базе — возвращает все существующие наряды
 * пары, новые не создаёт (500 больше нет).
 */
@AutoConfigureMockMvc
class PmWorkOrderUniquenessE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    UUID planId;

    @BeforeEach
    void setUpPlan() throws Exception {
        resetOpsWorld();
        planId = createPlan();
    }

    @Test
    void create_pmOriginDuplicateActivePair409_workOrderNotCreated() throws Exception {
        createPmWorkOrder(d.store1Id());

        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(pmBody(d.store1Id()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("У плана ППР уже есть активный наряд на этот магазин"));

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE pm_plan_id = ? AND store_id = ?",
                Integer.class, planId, d.store1Id());
        assertThat(count).isEqualTo(1);
    }

    @Test
    void generate_withDuplicateActiveOrdersInDb_returnsBothWithoutNew() throws Exception {
        UUID wo1 = insertActivePmWorkOrder(d.store1Id());
        UUID wo2 = insertActivePmWorkOrder(d.store1Id()); // дубль пары — «старые данные» до правила

        var result = generateWithStores(d.store1Id());

        assertThat(result).hasSize(2);
        assertThat(result.stream().map(wo -> wo.get("id")))
                .containsExactlyInAnyOrder(wo1.toString(), wo2.toString());
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE pm_plan_id = ? AND store_id = ?",
                Integer.class, planId, d.store1Id());
        assertThat(count).isEqualTo(2);
    }

    @Test
    void generate_withoutActiveOrder_createsOne_thenReturnsSame() throws Exception {
        var first = generateWithStores(d.store1Id());
        assertThat(first).hasSize(1);

        var second = generateWithStores(d.store1Id());
        assertThat(second).hasSize(1);
        assertThat(second.get(0).get("id")).isEqualTo(first.get(0).get("id"));

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE pm_plan_id = ?", Integer.class, planId);
        assertThat(count).isEqualTo(1);
    }

    // ============================ helpers ============================

    private Map<String, Object> pmBody(UUID storeId) {
        return Map.of(
                "storeId", storeId.toString(),
                "origin", "PM",
                "pmPlanId", planId.toString(),
                "title", "ручной наряд ППР",
                "priority", "MEDIUM");
    }

    private UUID createPlan() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/pm-plans")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "networkId", d.networkId().toString(),
                                "name", "ППР холодильники",
                                "kind", "MONTHLY",
                                "durationHours", 2,
                                "slaPolicyId", d.slaPolicyId().toString(),
                                "nextDueAt", "2026-12-09T10:00:00Z"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString((String) objectMapper
                .readValue(result.getResponse().getContentAsString(), Map.class).get("id"));
    }

    private UUID createPmWorkOrder(UUID storeId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(pmBody(storeId))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString((String) objectMapper
                .readValue(result.getResponse().getContentAsString(), Map.class).get("id"));
    }

    /** Активный наряд пары напрямую в базе — как «старые данные» до введения правила. */
    private UUID insertActivePmWorkOrder(UUID storeId) {
        UUID woId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO work_order (id, number, network_id, store_id, origin, title, priority, status, pm_plan_id, sla_policy_id)
                VALUES (?, ?, ?, ?, 'PM', 'Наряд ППР (старые данные)', 'MEDIUM', 'NEW', ?, ?)
                """, woId, "WO-UQ-" + UUID.randomUUID().toString().substring(0, 8),
                d.networkId(), storeId, planId, d.slaPolicyId());
        return woId;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> generateWithStores(UUID... storeIds) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/pm-plans/{id}/generate", planId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("storeIds",
                                java.util.Arrays.stream(storeIds).map(UUID::toString).toList()))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), List.class);
    }
}
