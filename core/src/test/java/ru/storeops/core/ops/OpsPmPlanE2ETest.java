package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
 * E2E: /api/pm-plans — CRUD плана, генерация нарядов origin=PM (копия чек-листа,
 * идемпотентность по (pm_plan_id, store_id)), архив.
 */
@AutoConfigureMockMvc
class OpsPmPlanE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    UUID planId;

    @BeforeEach
    void setUpPlan() throws Exception {
        resetOpsWorld();
        planId = createPlan();
    }

    @Test
    void create_and_get() throws Exception {
        mockMvc.perform(get("/api/pm-plans/{id}", planId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(planId.toString()))
                .andExpect(jsonPath("$.kind").value("MONTHLY"))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.checklistTemplate.length()").value(2))
                .andExpect(jsonPath("$.slaPolicyId").value(d.slaPolicyId().toString()));
    }

    @Test
    void create_byTechnician403() throws Exception {
        mockMvc.perform(post("/api/pm-plans")
                        .header("Authorization", "Bearer " + tech1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(planBody())))
                .andExpect(status().isForbidden());
    }

    @Test
    void patch_updatesFields() throws Exception {
        // PATCH принимает полное тело PmPlanUpsert (OpenAPI)
        Map<String, Object> body = new java.util.HashMap<>(planBody());
        body.put("name", "переименованный");

        mockMvc.perform(patch("/api/pm-plans/{id}", planId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("переименованный"));
    }

    @Test
    void archive_setsInactive() throws Exception {
        mockMvc.perform(post("/api/pm-plans/{id}/archive", planId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void generate_createsPmWorkOrdersWithChecklistCopy() throws Exception {
        var result = generateWithStores(d.store1Id(), d.store2Id());

        assertThat(result).hasSize(2);
        for (Map<String, Object> wo : result) {
            assertThat(wo.get("origin")).isEqualTo("PM");
            assertThat(wo.get("pmPlanId")).isEqualTo(planId.toString());
            assertThat(wo.get("status")).isEqualTo("NEW");
            assertThat((String) wo.get("number")).matches("WO-2026-\\d{6}");
            assertThat((List<?>) wo.get("checklistTemplate")).hasSize(2); // копия шаблона из плана
        }

        var dbRows = jdbc.queryForList("SELECT status, priority, sla_policy_id FROM work_order WHERE pm_plan_id = ?", planId);
        assertThat(dbRows).hasSize(2);
        assertThat(dbRows.get(0).get("priority")).isEqualTo("MEDIUM");

        assertThat(outboxRepository.findAll().stream().map(r -> r.eventType()))
                .contains("pm.generated");
    }

    @Test
    void generate_isIdempotent_returnsExistingAndCreatesMissing() throws Exception {
        var first = generateWithStores(d.store1Id());
        var second = generateWithStores(d.store1Id(), d.store2Id());

        // существующий наряд магазина 1 возвращён тем же id, магазину 2 создан новый
        assertThat(second).hasSize(2);
        assertThat(second.get(0).get("id")).isEqualTo(first.get(0).get("id"));
        assertThat(second.get(1).get("id")).isNotEqualTo(first.get(0).get("id"));

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE pm_plan_id = ?", Integer.class, planId);
        assertThat(count).isEqualTo(2);
    }

    @Test
    void generate_onArchivedPlan409() throws Exception {
        mockMvc.perform(post("/api/pm-plans/{id}/archive", planId)
                .header("Authorization", "Bearer " + dispatcherToken())).andExpect(status().isOk());

        mockMvc.perform(post("/api/pm-plans/{id}/generate", planId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("storeIds", List.of(d.store1Id().toString())))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("План архивирован — генерация недоступна"));
    }

    // ============================ helpers ============================

    private Map<String, Object> planBody() {
        return Map.of(
                "networkId", d.networkId().toString(),
                "name", "ППР холодильники",
                "kind", "MONTHLY",
                "durationHours", 2,
                "slaPolicyId", d.slaPolicyId().toString(),
                "checklistTemplate", List.of(
                        Map.of("id", "1", "question", "Температура в норме?"),
                        Map.of("id", "2", "question", "Компрессор без наледи?")),
                "nextDueAt", "2026-12-09T10:00:00Z");
    }

    private UUID createPlan() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/pm-plans")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(planBody())))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString((String) readJson(result).get("id"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readJson(MvcResult result) throws java.io.UnsupportedEncodingException {
        return objectMapper.readValue(result.getResponse().getContentAsString(), Map.class);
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
