package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.ops.application.WorkOrderService;
import ru.storeops.core.ops.support.OpsE2eBase;

/**
 * E2E: /api/incidents — создание с авто-нарядом (одна транзакция, события),
 * отмена с каскадом на наряд в NEW/ASSIGNED, RBAC.
 */
@AutoConfigureMockMvc
class OpsIncidentE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired WorkOrderService workOrderService;

    UUID incidentId;
    UUID woId;

    @BeforeEach
    void setUpIncident() throws Exception {
        resetOpsWorld();
        incidentId = createIncident(d.store1Id());
        woId = jdbc.queryForObject("SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);
    }

    @Test
    void create_returnsIncidentWithWorkOrderIdAndEvents() throws Exception {
        assertThat(woId).isNotNull();
        var wo = jdbc.queryForMap(
                "SELECT origin, status, sla_policy_id FROM work_order WHERE id = ?", woId);
        assertThat(wo.get("origin")).isEqualTo("INCIDENT");
        assertThat(wo.get("status")).isEqualTo("NEW");
        assertThat(wo.get("sla_policy_id")).isEqualTo(d.slaPolicyId());

        assertThat(outboxRepository.findAll().stream().map(r -> r.eventType()))
                .contains("incident.created", "wo.created");
    }

    @Test
    void create_byStoreDirectorOfOtherStore403() throws Exception {
        mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + director1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store2Id().toString(), // чужой магазин
                                "category", "поломка",
                                "priority", "HIGH",
                                "description", "Не работает"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void create_byStoreDirectorOfOwnStore201() throws Exception {
        mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + director1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store1Id().toString(),
                                "category", "поломка",
                                "priority", "LOW",
                                "description", "Мигает свет"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.source").value("MANUAL"))
                .andExpect(jsonPath("$.workOrderId").isNotEmpty());
    }

    @Test
    void get_byId() throws Exception {
        mockMvc.perform(get("/api/incidents/{id}", incidentId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(incidentId.toString()))
                .andExpect(jsonPath("$.status").value("REGISTERED"))
                .andExpect(jsonPath("$.workOrderId").value(woId.toString()));
    }

    @Test
    void cancel_cancelsIncidentAndLinkedNewWorkOrder() throws Exception {
        mockMvc.perform(post("/api/incidents/{id}/cancel", incidentId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "ложная тревога"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(jdbc.queryForObject("SELECT status FROM incident WHERE id = ?", String.class, incidentId))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, woId))
                .isEqualTo("CANCELLED");
    }

    @Test
    void cancel_cancelsLinkedAssignedWorkOrder() throws Exception {
        assignWorkOrder();

        mockMvc.perform(post("/api/incidents/{id}/cancel", incidentId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "отмена"))))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, woId))
                .isEqualTo("CANCELLED");
    }

    @Test
    void cancel_withWorkOrderInProgress409() throws Exception {
        assignWorkOrder();
        // до IN_PROGRESS через переходы (check-in HTTP — зона fulfillment, тут WorkOrderPort)
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                .header("Authorization", "Bearer " + tech1Token())).andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/en-route", woId)
                .header("Authorization", "Bearer " + tech1Token())).andExpect(status().isOk());
        workOrderService.checkIn(woId, d.tech1Id());

        mockMvc.perform(post("/api/incidents/{id}/cancel", incidentId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "поздно"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(
                        "Отмена инцидента недоступна: связанный наряд уже в статусе IN_PROGRESS"));
    }

    @Test
    void cancel_byManager403() throws Exception {
        mockMvc.perform(post("/api/incidents/{id}/cancel", incidentId)
                        .header("Authorization", "Bearer " + director1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "нет прав"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void list_byContractorUser403() throws Exception {
        mockMvc.perform(get("/api/incidents").header("Authorization", "Bearer " + managerXToken()))
                .andExpect(status().isForbidden());
    }

    // ============================ helpers ============================

    private UUID createIncident(UUID storeId) throws Exception {
        var result = mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", storeId.toString(),
                                "category", "течь",
                                "priority", "MEDIUM",
                                "description", "Течёт хладагент"))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString((String) objectMapper
                .readValue(result.getResponse().getContentAsString(), java.util.Map.class)
                .get("id"));
    }

    private void assignWorkOrder() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk());
    }
}
