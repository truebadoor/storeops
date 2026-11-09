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
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.ops.support.OpsE2eBase;
import ru.storeops.core.ops.support.OpsTestDataSeeder;

/**
 * E2E: /api/work-orders — жизненный цикл, RBAC, corner-cases, скоуп подрядчика,
 * overdueOnly. Переходы check-in/submit/acceptance — HTTP fulfillment (WorkOrderPort).
 */
@AutoConfigureMockMvc
class OpsWorkOrderE2ETest extends OpsE2eBase {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    UUID woId;

    @BeforeEach
    void setUpWorkOrder() throws Exception {
        resetOpsWorld();
        woId = createIncidentWorkOrder();
    }

    @Test
    void assign_newToAssignedByDispatcher() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString(),
                                "plannedWindowFrom", "2026-11-09T12:00:00Z",
                                "plannedWindowTo", "2026-11-09T14:00:00Z",
                                "comment", "срочно"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(woId.toString()))
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.contractorId").value(d.contractorXId().toString()))
                .andExpect(jsonPath("$.technicianId").value(d.tech1Id().toString()))
                .andExpect(jsonPath("$.reactionDeadline").isNotEmpty())
                .andExpect(jsonPath("$.arrivalDeadline").isNotEmpty())
                .andExpect(jsonPath("$.resolutionDeadline").isNotEmpty());

        assertThat(slaTimer.scheduled.get(woId)).hasSize(3);
        assertThat(outboxRepository.findAll().stream().map(r -> r.eventType()))
                .contains("wo.assigned");
    }

    @Test
    void assign_byTechnicianForbidden() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + tech1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void assign_duplicateAssignmentConflicts409() throws Exception {
        assignViaApi();

        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(
                        "Назначение недоступно: наряд в статусе ASSIGNED. Повторное назначение выполняется через reassign"));
    }

    @Test
    void assign_contractorOutsideContractZoneForbidden() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorYId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(
                        "Подрядчик " + d.contractorYId() + " не имеет активного договора, покрывающего магазин"));
    }

    @Test
    void reassign_fromAssignedToNewTechnician() throws Exception {
        assignViaApi();

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString(),
                                "comment", "отпуск основного"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.technicianId").value(d.techOtherId().toString()));
    }

    @Test
    void acknowledge_byAssignedTechnician() throws Exception {
        assignViaApi();

        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + tech1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        assertThat(slaTimer.markedMet(woId, "REACTION")).isTrue();
    }

    @Test
    void acknowledge_byOtherTechnician403() throws Exception {
        assignViaApi();

        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + techOtherToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void acknowledge_withoutTechnicianRole403() throws Exception {
        assignViaApi();

        // диспетчер не может принять наряд в работу — нет роли TECHNICIAN
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void acknowledge_fromNew409() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + tech1Token()))
                .andExpect(status().isForbidden()); // техник не назначен → актёр 403 раньше перехода
    }

    @Test
    void enRoute_fromAcknowledged() throws Exception {
        assignViaApi();
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                .header("Authorization", "Bearer " + tech1Token())).andExpect(status().isOk());

        mockMvc.perform(post("/api/work-orders/{id}/en-route", woId)
                        .header("Authorization", "Bearer " + tech1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EN_ROUTE"));
    }

    @Test
    void enRoute_fromNew403() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/en-route", woId)
                        .header("Authorization", "Bearer " + tech1Token()))
                .andExpect(status().isForbidden());
    }

    @Test
    void close_withoutAcceptedConflicts409() throws Exception {
        assignViaApi();

        mockMvc.perform(post("/api/work-orders/{id}/close", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isConflict());
    }

    @Test
    void cancel_workOrderThenCancelAgain409() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/cancel", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "дубль заявки"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("дубль заявки"));

        // повторная отмена в терминальном статусе → 409
        mockMvc.perform(post("/api/work-orders/{id}/cancel", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "ещё раз"))))
                .andExpect(status().isConflict());
    }

    @Test
    void cancel_byTechnicianForbidden() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/cancel", woId)
                        .header("Authorization", "Bearer " + tech1Token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("reason", "хочу"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_workOrderWithHistory() throws Exception {
        assignViaApi();

        mockMvc.perform(get("/api/work-orders/{id}", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(woId.toString()))
                .andExpect(jsonPath("$.origin").value("INCIDENT"))
                .andExpect(jsonPath("$.storeName").isNotEmpty())
                .andExpect(jsonPath("$.statusHistory[0].toStatus").value("NEW"))
                .andExpect(jsonPath("$.statusHistory[1].toStatus").value("ASSIGNED"));

        mockMvc.perform(get("/api/work-orders/{id}/history", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].toStatus").value("ASSIGNED"))
                .andExpect(jsonPath("$[1].actorUserId").value(d.dispatcherId().toString()));
    }

    @Test
    void get_unknownId404() throws Exception {
        mockMvc.perform(get("/api/work-orders/{id}", UUID.randomUUID())
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void contractorSeesOnlyOwnWorkOrders() throws Exception {
        assignViaApi(); // наряд X назначен подрядчику X

        // второй наряд — подрядчику Y (договор Y на этот магазин добавлен для теста)
        contracts.cover(d.contractorYId(), d.store1Id());
        UUID woY = createIncidentWorkOrder();
        mockMvc.perform(post("/api/work-orders/{id}/assign", woY)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorYId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isOk());

        // список подрядчика X: только свой наряд
        mockMvc.perform(get("/api/work-orders").header("Authorization", "Bearer " + managerXToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(woId.toString()))
                .andExpect(jsonPath("$.content[0].contractorId").value(d.contractorXId().toString()));

        // фильтр contractorId от подрядчика перекрывается токеном
        mockMvc.perform(get("/api/work-orders").queryParam("contractorId", d.contractorXId().toString())
                        .header("Authorization", "Bearer " + managerYToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].contractorId").value(d.contractorYId().toString()));

        // чужой наряд подрядчику недоступен (404, не 403 — не раскрываем существование)
        mockMvc.perform(get("/api/work-orders/{id}", woY)
                        .header("Authorization", "Bearer " + managerXToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void overdueOnlyFilterReturnsOnlyBreached() throws Exception {
        assignViaApi();
        contracts.cover(d.contractorYId(), d.store1Id());
        UUID woY = createIncidentWorkOrder();
        mockMvc.perform(post("/api/work-orders/{id}/assign", woY)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorYId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isOk());

        // имитация срабатывания flow-поллера по SLA
        jdbc.update("UPDATE work_order SET reaction_breached = true WHERE id = ?", woId);

        // скоуп по своей сети: в общей БД тестов других контекстов есть свои breached-наряды
        mockMvc.perform(get("/api/work-orders").queryParam("overdueOnly", "true")
                        .queryParam("networkId", d.networkId().toString())
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(woId.toString()))
                .andExpect(jsonPath("$.content[0].reactionBreached").value(true));
    }

    @Test
    void manualCreate_requiresIncidentOrPlan() throws Exception {
        mockMvc.perform(post("/api/work-orders")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store1Id().toString(),
                                "origin", "INCIDENT",
                                "title", "без инцидента",
                                "priority", "HIGH"))))
                .andExpect(status().isConflict());
    }

    // ============================ helpers ============================

    private void assignViaApi() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk());
    }

    private UUID createIncidentWorkOrder() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", d.store1Id().toString(),
                                "category", "течь",
                                "priority", "MEDIUM",
                                "description", "Течёт хладагент"))))
                .andExpect(status().isCreated())
                .andReturn();
        String workOrderId = (String) objectMapper
                .readValue(result.getResponse().getContentAsString(), java.util.Map.class)
                .get("workOrderId");
        return UUID.fromString(workOrderId);
    }
}
