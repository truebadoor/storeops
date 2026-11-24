package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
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
import ru.storeops.core.shared.domain.Role;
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
    void list_networkScopedRoleForeignNetworkFilterYieldsEmpty() throws Exception {
        // #80: NETWORK_MANAGER (скоуп сети X) с фильтром по ЧУЖОЙ сети — пересечение пусто:
        // пустой список, а не подмена фильтра скоупом (раньше фильтр молча игнорировался)
        String mgrToken = token(UUID.randomUUID(), "mgr-x-" + UUID.randomUUID(),
                Set.of(Role.NETWORK_MANAGER), d.networkId(), null, null);
        String foreignNetwork = UUID.randomUUID().toString();

        // без фильтра — свой скоуп: наряд сети X виден
        mockMvc.perform(get("/api/work-orders")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // чужая сеть в фильтре — честное пустое пересечение
        mockMvc.perform(get("/api/work-orders")
                        .queryParam("networkId", foreignNetwork)
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // нескоупнутый dispatcher с фильтром сети X — фильтр применяется как раньше
        mockMvc.perform(get("/api/work-orders")
                        .queryParam("networkId", d.networkId().toString())
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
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

    // ================= W6-1: CONTRACTOR_MANAGER назначает своих техников (решение владельца 2026-11-21) =================

    @Test
    void assign_byContractorManagerForeignContractorForbidden403() throws Exception {
        // чужой contractorId в теле — ошибка клиента: 403 с человекочитаемой причиной
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorYId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Подрядчик назначает только своих техников"));
    }

    @Test
    void assign_byContractorManagerOnNewOrderHidden404() throws Exception {
        // NEW-наряд (contractorId = null) подрядчику не виден: «забрать» его нельзя —
        // 404, как requireReadScope (в скоупе подрядчика NEW-нарядов нет)
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void assign_byContractorManagerOnReopenedOwnWorkOrder() throws Exception {
        // наряд своего подрядчика в REOPENED (после reject директора) — подрядчик
        // переназначает своего техника: assign NEW|REOPENED → ASSIGNED, дедлайны/таймеры заново
        assignViaApi();
        jdbc.update("UPDATE work_order SET status = 'REOPENED' WHERE id = ?", woId);

        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString(),
                                "comment", "переназначение после отказа директора"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.contractorId").value(d.contractorXId().toString()))
                .andExpect(jsonPath("$.technicianId").value(d.techOtherId().toString()))
                .andExpect(jsonPath("$.reactionDeadline").isNotEmpty());

        assertThat(slaTimer.scheduled.get(woId)).isNotEmpty();
        assertThat(outboxRepository.findAll().stream().map(r -> r.eventType()))
                .contains("wo.assigned");
    }

    @Test
    void assign_byContractorManagerForeignTechnician409() throws Exception {
        // свой наряд, чужой техник — validateTechnician: DomainRuleViolation → 409
        // (конвенция репо: доменное нарушение = конфликт)
        assignViaApi();
        jdbc.update("UPDATE work_order SET status = 'REOPENED' WHERE id = ?", woId);

        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Пользователь " + d.techYId() + " не является активным техником подрядчика"));
    }

    @Test
    void reassign_byContractorManagerOwnTechnician() throws Exception {
        // dispatcher назначает подрядчика без техника (валидный флоу: техника назначает подрядчик,
        // validateTechnician пропускает null) — подрядчик назначает своего техника (ASSIGNED → ASSIGNED)
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString()))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woId)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.technicianId").value(d.tech1Id().toString()));
    }

    @Test
    void reassign_byContractorManagerForeignWorkOrder404() throws Exception {
        // наряд чужого подрядчика подрядчику недоступен и на reassign (404, как requireReadScope)
        contracts.cover(d.contractorYId(), d.store1Id());
        UUID woY = createIncidentWorkOrder();
        mockMvc.perform(post("/api/work-orders/{id}/assign", woY)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorYId().toString(),
                                "technicianId", d.techYId().toString()))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woY)
                        .header("Authorization", "Bearer " + managerXToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isNotFound());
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
    void reassign_withExplicitWindowApplies_withoutWindowKeepsPrevious() throws Exception {
        // #81: assign с окном → reassign с ЯВНЫМ окном перезаписывает; reassign без окна сохраняет
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString(),
                                "plannedWindowFrom", "2026-11-09T10:00:00Z",
                                "plannedWindowTo", "2026-11-09T12:00:00Z"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plannedWindowFrom").value("2026-11-09T10:00:00Z"));

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.techOtherId().toString(),
                                "plannedWindowFrom", "2026-11-20T08:00:00Z",
                                "plannedWindowTo", "2026-11-20T10:00:00Z"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plannedWindowFrom").value("2026-11-20T08:00:00Z"))
                .andExpect(jsonPath("$.plannedWindowTo").value("2026-11-20T10:00:00Z"));

        mockMvc.perform(post("/api/work-orders/{id}/reassign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", d.contractorXId().toString(),
                                "technicianId", d.tech1Id().toString()))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/work-orders/{id}", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plannedWindowFrom").value("2026-11-20T08:00:00Z"))
                .andExpect(jsonPath("$.plannedWindowTo").value("2026-11-20T10:00:00Z"));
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
    void get_freeChecklistItem_returnsLabelWithoutId() throws Exception {
        // #183: инцидентный наряд без шаблона — свободный пункт хранится текстом; в агрегате
        // карточки он читается как {label, answer} — подпись видна диспетчеру и директору
        jdbc.update("""
                INSERT INTO visit (id, work_order_id, technician_id, checkin_at, latitude,
                                   longitude, geofence_ok, checklist_result, status)
                VALUES (?, ?, ?, '2026-11-09T11:30:00Z', 55.751, 37.618, true,
                        '[{"label":"Замена фильтра","answer":"OK"},{"label":"Проверка температуры","answer":"FAIL","comment":"+12°C"}]',
                        'COMPLETED')
                """, UUID.randomUUID(), woId, d.tech1Id());

        mockMvc.perform(get("/api/work-orders/{id}", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visits[0].checklistResult[0].label").value("Замена фильтра"))
                .andExpect(jsonPath("$.visits[0].checklistResult[0].answer").value("OK"))
                .andExpect(jsonPath("$.visits[0].checklistResult[0].id").doesNotExist())
                .andExpect(jsonPath("$.visits[0].checklistResult[1].answer").value("FAIL"))
                .andExpect(jsonPath("$.visits[0].checklistResult[1].comment").value("+12°C"));
    }

    @Test
    void get_unknownId404() throws Exception {
        mockMvc.perform(get("/api/work-orders/{id}", UUID.randomUUID())
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void get_detailReturnsAggregatesAndContractorName() throws Exception {
        // до назначения: подрядчика нет — ключ contractorName отсутствует, таймеров нет
        mockMvc.perform(get("/api/work-orders/{id}", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contractorName").doesNotExist())
                .andExpect(jsonPath("$.slaTimers.length()").value(0));

        assignViaApi();

        UUID visitId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO sla_timer (id, work_order_id, kind, due_at) VALUES
                (?, ?, 'REACTION', '2026-11-09T11:00:00Z'),
                (?, ?, 'ARRIVAL', '2026-11-09T12:00:00Z'),
                (?, ?, 'RESOLUTION', '2026-11-09T14:00:00Z')
                """, UUID.randomUUID(), woId, UUID.randomUUID(), woId, UUID.randomUUID(), woId);
        jdbc.update("""
                INSERT INTO visit (id, work_order_id, technician_id, checkin_at, checkout_at, latitude,
                                   longitude, geofence_ok, distance_m, checklist_result, status)
                VALUES (?, ?, ?, '2026-11-09T11:30:00Z', '2026-11-09T12:30:00Z', 55.751, 37.618,
                        true, 42,
                        '[{"id":"step-1","answer":"OK","comment":"в порядке"},{"id":"step-2","answer":"FAIL"}]',
                        'COMPLETED')
                """, visitId, woId, d.tech1Id());
        jdbc.update("""
                INSERT INTO part_consumption (id, work_order_id, name, part_code, quantity, unit,
                                              unit_price, recorded_by)
                VALUES (?, ?, 'Хладагент R-32', 'R32-1кг', 2, 'шт', 3500.00, ?)
                """, UUID.randomUUID(), woId, d.tech1Id());
        jdbc.update("""
                INSERT INTO acceptance (id, work_order_id, decision, comment, decided_by, decided_at)
                VALUES (?, ?, 'REJECTED', 'не устранено', ?, '2026-11-09T13:00:00Z')
                """, UUID.randomUUID(), woId, d.dispatcherId());
        jdbc.update("""
                INSERT INTO attachment (id, work_order_id, kind, storage_key, content_type,
                                        size_bytes, original_name)
                VALUES (?, ?, 'DOCUMENT', 'wo/doc1.pdf', 'application/pdf', 1024, 'акт.pdf')
                """, UUID.randomUUID(), woId);
        jdbc.update("""
                INSERT INTO attachment (id, visit_id, kind, storage_key, content_type,
                                        size_bytes, original_name)
                VALUES (?, ?, 'PHOTO_BEFORE', 'visit/photo1.jpg', 'image/jpeg', 2048, 'фото.jpg')
                """, UUID.randomUUID(), visitId);
        // #79: создатель для резолва имени в read-model
        jdbc.update("UPDATE work_order SET created_by = ? WHERE id = ?", d.dispatcherId(), woId);

        mockMvc.perform(get("/api/work-orders/{id}", woId)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contractorName").isNotEmpty())
                .andExpect(jsonPath("$.slaTimers.length()").value(3))
                .andExpect(jsonPath("$.slaTimers[0].kind").isNotEmpty())
                .andExpect(jsonPath("$.slaTimers[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.visits.length()").value(1))
                .andExpect(jsonPath("$.visits[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.visits[0].geofenceOk").value(true))
                .andExpect(jsonPath("$.visits[0].coordinateSource").value("GPS"))
                .andExpect(jsonPath("$.visits[0].checklistResult[0].id").value("step-1"))
                .andExpect(jsonPath("$.visits[0].checklistResult[0].answer").value("OK"))
                .andExpect(jsonPath("$.visits[0].checklistResult[1].answer").value("FAIL"))
                .andExpect(jsonPath("$.visits[0].attachments.length()").value(1))
                .andExpect(jsonPath("$.visits[0].attachments[0].kind").value("PHOTO_BEFORE"))
                .andExpect(jsonPath("$.parts.length()").value(1))
                .andExpect(jsonPath("$.parts[0].name").value("Хладагент R-32"))
                .andExpect(jsonPath("$.parts[0].quantity").value(2.0))
                .andExpect(jsonPath("$.acceptances.length()").value(1))
                .andExpect(jsonPath("$.acceptances[0].decision").value("REJECTED"))
                .andExpect(jsonPath("$.acceptances[0].decidedByName").value("Диспетчер"))
                .andExpect(jsonPath("$.createdByName").value("Диспетчер"))
                .andExpect(jsonPath("$.attachments.length()").value(2))
                .andExpect(jsonPath("$.attachments[*].downloadUrl").isNotEmpty());
    }

    @Test
    void list_itemsOmitAggregates() throws Exception {
        assignViaApi();

        // фильтр по технику — чтобы выбрать наряд именно этого теста (БД общая для всех классов)
        mockMvc.perform(get("/api/work-orders").param("technicianId", d.tech1Id().toString())
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(woId.toString()))
                .andExpect(jsonPath("$.content[0].contractorName").isNotEmpty())
                .andExpect(jsonPath("$.content[0].statusHistory").doesNotExist())
                .andExpect(jsonPath("$.content[0].act").doesNotExist())
                .andExpect(jsonPath("$.content[0].slaTimers").doesNotExist())
                .andExpect(jsonPath("$.content[0].visits").doesNotExist())
                .andExpect(jsonPath("$.content[0].parts").doesNotExist())
                .andExpect(jsonPath("$.content[0].acceptances").doesNotExist())
                .andExpect(jsonPath("$.content[0].attachments").doesNotExist());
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
