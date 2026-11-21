package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Acceptance + acts E2E: director decision, DRAFT act on accept, acts scope, confirmation. */
class AcceptanceActE2ETest extends FulfillmentE2EBase {

    private static final Pattern ACT_NUMBER = Pattern.compile("^ACT-2026-\\d{6}$");

    private String acceptanceBody(String decision, String comment) {
        StringBuilder body = new StringBuilder("{\"decision\": \"").append(decision).append("\"");
        if (comment != null) {
            body.append(", \"comment\": \"").append(comment).append("\"");
        }
        return body.append("}").toString();
    }

    @Test
    void accept_createsDraftAct_andEmitsActCreated() throws Exception {
        // decide() читает снапшот до и после перехода: сначала SUBMITTED, затем ACCEPTED
        when(workOrderPort.snapshot(data.workOrderId))
                .thenReturn(data.snapshot("SUBMITTED"), data.snapshot("ACCEPTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("ACCEPTED", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.id").value(data.workOrderId.toString()));

        verify(workOrderPort).accept(data.workOrderId, data.directorId);

        assertThat(data.count("acceptance", data.workOrderId)).isEqualTo(1);
        String decision = jdbc.queryForObject(
                "SELECT decision FROM acceptance WHERE work_order_id = ?", String.class, data.workOrderId);
        assertThat(decision).isEqualTo("ACCEPTED");

        // акт DRAFT, сумма 0, номер ACT-YYYY-NNNNNN, скоуп из снапшота
        var act = jdbc.queryForMap(
                "SELECT number, amount, status, network_id, contractor_id, store_id FROM act WHERE work_order_id = ?",
                data.workOrderId);
        assertThat((String) act.get("number")).matches(ACT_NUMBER);
        assertThat(((Number) act.get("amount")).intValue()).isZero();
        assertThat(act.get("status")).isEqualTo("DRAFT");
        assertThat(act.get("network_id")).isEqualTo(data.networkId);
        assertThat(act.get("contractor_id")).isEqualTo(data.contractorId);
        assertThat(act.get("store_id")).isEqualTo(data.storeId);

        var events = outboxEvents("act.created");
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().aggregateType()).isEqualTo("act");
        assertThat(payloadOf(events.getFirst()))
                .containsEntry("actNumber", act.get("number"))
                .containsEntry("workOrderId", data.workOrderId.toString());
    }

    @Test
    void accept_nonSubmittedStatus_conflict409_nothingSaved() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));
        org.mockito.Mockito.doThrow(new DomainRuleViolationException("Принять можно только наряд в статусе SUBMITTED"))
                .when(workOrderPort).accept(data.workOrderId, data.directorId);

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("ACCEPTED", null)))
                .andExpect(status().isConflict());

        assertThat(data.count("acceptance", data.workOrderId)).isZero();
        assertThat(data.count("act", data.workOrderId)).isZero();
    }

    @Test
    void accept_wrongStoreDirector_forbidden403() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director2()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("ACCEPTED", null)))
                .andExpect(status().isForbidden());

        verify(workOrderPort, never()).accept(any(), any());
    }

    @Test
    void accept_byTechnician_forbidden403() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("ACCEPTED", null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void accept_invalidDecision_400() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("MAYBE", null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reject_withoutComment_badRequest400_nothingSaved() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("REJECTED", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("При отклонении наряда обязательно укажите причину"));

        verify(workOrderPort, never()).reject(any(), any(), any());
        assertThat(data.count("acceptance", data.workOrderId)).isZero();
    }

    @Test
    void reject_blankComment_badRequest400_nothingSaved() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("REJECTED", "   ")))
                .andExpect(status().isBadRequest());

        verify(workOrderPort, never()).reject(any(), any(), any());
        assertThat(data.count("acceptance", data.workOrderId)).isZero();
    }

    @Test
    void reject_callsPortRejectAndSavesDecision_noActCreated() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("REJECTED", "Недостаточная укомплектованность")))
                .andExpect(status().isOk());

        verify(workOrderPort).reject(eq(data.workOrderId), eq(data.directorId),
                eq("Недостаточная укомплектованность"));

        String decision = jdbc.queryForObject(
                "SELECT decision FROM acceptance WHERE work_order_id = ?", String.class, data.workOrderId);
        assertThat(decision).isEqualTo("REJECTED");
        assertThat(data.count("act", data.workOrderId)).isZero();
        assertThat(outboxEvents("act.created")).isEmpty();
    }

    @Test
    void acceptancesHistory_visibleToParticipants_foreignContractorForbidden() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        // reopen-цикл: reject, затем accept
        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("REJECTED", "Переделать")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/acceptance", data.workOrderId)
                        .header("Authorization", bearer(data.director()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(acceptanceBody("ACCEPTED", null)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/work-orders/{id}/acceptances", data.workOrderId)
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].decision").value("REJECTED"))
                .andExpect(jsonPath("$[1].decision").value("ACCEPTED"));

        mockMvc.perform(get("/api/work-orders/{id}/acceptances", data.workOrderId)
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/work-orders/{id}/acceptances", data.workOrderId)
                        .header("Authorization", bearer(data.contractorManager2())))
                .andExpect(status().isForbidden());
    }

    @Test
    void actsList_scopedByContractorForContractorUsers() throws Exception {
        UUID ownAct = UUID.randomUUID();
        UUID foreignAct = UUID.randomUUID();
        UUID foreignWo = UUID.randomUUID();
        data.insertWorkOrder(foreignWo, "ACCEPTED", data.technician2Id, data.contractor2Id, data.store2Id);
        data.insertAct(ownAct, data.workOrderId, "ACT-2026-000001", "DRAFT", data.contractorId, data.storeId);
        data.insertAct(foreignAct, foreignWo, "ACT-2026-000002", "DRAFT", data.contractor2Id, data.store2Id);

        // свой подрядчик — только свои
        var own = mockMvc.perform(get("/api/acts")
                        .header("Authorization", bearer(data.contractorManager())))
                .andExpect(status().isOk())
                .andReturn();
        String ownBody = own.getResponse().getContentAsString();
        assertThat(ownBody).contains("ACT-2026-000001");
        assertThat(ownBody).doesNotContain("ACT-2026-000002");

        // чужой подрядчик — только свои
        var foreign = mockMvc.perform(get("/api/acts")
                        .header("Authorization", bearer(data.contractorManager2())))
                .andExpect(status().isOk())
                .andReturn();
        String foreignBody = foreign.getResponse().getContentAsString();
        assertThat(foreignBody).contains("ACT-2026-000002");
        assertThat(foreignBody).doesNotContain("ACT-2026-000001");

        // служебные роли — все (одна сеть)
        mockMvc.perform(get("/api/acts")
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // менеджер сети — по скоупу сети (все акты этой сети)
        mockMvc.perform(get("/api/acts")
                        .header("Authorization", bearer(data.networkManager())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // фильтр по статусу
        mockMvc.perform(get("/api/acts?status=CONFIRMED")
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // директор магазина — по своему магазину
        mockMvc.perform(get("/api/acts")
                        .header("Authorization", bearer(data.director())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void act_getById_scoped() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000003", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(get("/api/acts/{id}", actId)
                        .header("Authorization", bearer(data.contractorManager())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("ACT-2026-000003"))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mockMvc.perform(get("/api/acts/{id}", actId)
                        .header("Authorization", bearer(data.contractorManager2())))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/acts/{id}", UUID.randomUUID())
                        .header("Authorization", bearer(data.admin())))
                .andExpect(status().isNotFound());
    }

    @Test
    void act_confirm_withAmount_confirmedAndEmitsActConfirmed() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000004", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.dispatcher()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 1500.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy").value(data.dispatcherId.toString()))
                .andExpect(jsonPath("$.confirmedAt").exists());

        var row = jdbc.queryForMap("SELECT amount, status, confirmed_by FROM act WHERE id = ?", actId);
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(((Number) row.get("amount")).doubleValue()).isEqualTo(1500.50);
        assertThat(row.get("confirmed_by")).isEqualTo(data.dispatcherId);

        var events = outboxEvents("act.confirmed");
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().aggregateId()).isEqualTo(actId.toString());
    }

    @Test
    void act_confirm_withoutAmount_keepsDraftZero() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000005", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.admin()))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        java.math.BigDecimal amount = jdbc.queryForObject(
                "SELECT amount FROM act WHERE id = ?", java.math.BigDecimal.class, actId);
        assertThat(amount).isEqualByComparingTo(java.math.BigDecimal.ZERO);
    }

    @Test
    void act_confirm_alreadyConfirmed_conflict409() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000006", "CONFIRMED", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.admin()))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("DRAFT")));
    }

    @Test
    void act_confirm_byTechnician_forbidden403() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000007", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    void act_confirm_byContractorManagerOwnAct() throws Exception {
        // W6 (решение владельца 2026-11-21): подрядчик подтверждает СВОЙ акт DRAFT → CONFIRMED
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000009", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.contractorManager()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 2500.75}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy").value(data.contractorManagerId.toString()))
                .andExpect(jsonPath("$.confirmedAt").exists());

        var row = jdbc.queryForMap("SELECT amount, status, confirmed_by FROM act WHERE id = ?", actId);
        assertThat(row.get("status")).isEqualTo("CONFIRMED");
        assertThat(((Number) row.get("amount")).doubleValue()).isEqualTo(2500.75);
        assertThat(row.get("confirmed_by")).isEqualTo(data.contractorManagerId);

        var events = outboxEvents("act.confirmed");
        assertThat(events).hasSize(1);
    }

    @Test
    void act_confirm_byContractorManagerForeignAct404() throws Exception {
        // чужой акт подрядчика скрыт: 404, не 403 — не раскрываем существование (как requireReadScope)
        UUID foreignWo = UUID.randomUUID();
        UUID foreignAct = UUID.randomUUID();
        data.insertWorkOrder(foreignWo, "ACCEPTED", data.technician2Id, data.contractor2Id, data.store2Id);
        data.insertAct(foreignAct, foreignWo, "ACT-2026-000010", "DRAFT", data.contractor2Id, data.store2Id);

        mockMvc.perform(post("/api/acts/{id}/confirm", foreignAct)
                        .header("Authorization", bearer(data.contractorManager()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void act_confirm_negativeAmount_400() throws Exception {
        UUID actId = UUID.randomUUID();
        data.insertAct(actId, data.workOrderId, "ACT-2026-000008", "DRAFT", data.contractorId, data.storeId);

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", bearer(data.dispatcher()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": -100}"))
                .andExpect(status().isBadRequest());
    }
}
