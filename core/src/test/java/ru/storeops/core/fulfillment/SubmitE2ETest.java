package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

/** Submit E2E: gate on photos + checklist before the ops transition; visit completion; event. */
class SubmitE2ETest extends FulfillmentE2EBase {

    @BeforeEach
    void setUpActiveVisit() {
        data.insertVisit(data.visitId, data.workOrderId, data.technicianId, "IN_PROGRESS");
    }

    private void uploadPhoto(String kind) throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", data.visitId)
                        .file(new MockMultipartFile("file", kind + ".jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", kind)
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isCreated());
    }

    private void saveChecklist(String body) throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void submit_withoutPhotos_409_withReadableDetail() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PHOTO_BEFORE")))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PHOTO_AFTER")));

        verify(workOrderPort, never()).submit(any(), any(), any());
        // визит не завершён
        String statusValue = jdbc.queryForObject(
                "SELECT status FROM visit WHERE id = ?", String.class, data.visitId);
        assertThat(statusValue).isEqualTo("IN_PROGRESS");
    }

    @Test
    void submit_withPhotosWithoutChecklist_409() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Чек-лист")));

        verify(workOrderPort, never()).submit(any(), any(), any());
    }

    @Test
    void submit_checklistAgainstTemplate_ok() throws Exception {
        // чек-лист валидируется на сохранении (PUT вернул бы 400 при неполном); здесь —
        // полный ответ по шаблону проходит и submit-гейт, и переход статуса
        when(workOrderPort.snapshot(data.workOrderId))
                .thenReturn(data.snapshot("IN_PROGRESS",
                        List.of(Map.of("id", "c1"), Map.of("id", "c2"))),
                        data.snapshot("SUBMITTED",
                                List.of(Map.of("id", "c1"), Map.of("id", "c2"))));
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");
        saveChecklist(checklistBody("c1", "OK", "c2", "FAIL"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        verify(workOrderPort).submit(eq(data.workOrderId), eq(data.technicianId), isNull());
    }

    @Test
    void submit_ok_completesVisitEmitsWoSubmitted() throws Exception {
        // submit() читает снапшот до и после перехода: сначала IN_PROGRESS, затем SUBMITTED
        when(workOrderPort.snapshot(data.workOrderId))
                .thenReturn(data.snapshot("IN_PROGRESS",
                                List.of(Map.of("id", "c1", "question", "Вопрос 1"),
                                        Map.of("id", "c2", "question", "Вопрос 2"))),
                        data.snapshot("SUBMITTED",
                                List.of(Map.of("id", "c1", "question", "Вопрос 1"),
                                        Map.of("id", "c2", "question", "Вопрос 2"))));
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");
        uploadPhoto("CHECKLIST_PHOTO");
        saveChecklist(checklistBody("c1", "OK", "c2", "NA"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"Работы выполнены\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(data.workOrderId.toString()))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        verify(workOrderPort).submit(eq(data.workOrderId), eq(data.technicianId), eq("Работы выполнены"));

        var row = jdbc.queryForMap("SELECT status, checkout_at FROM visit WHERE id = ?", data.visitId);
        assertThat(row.get("status")).isEqualTo("COMPLETED");
        assertThat(row.get("checkout_at")).isNotNull();

        var events = outboxEvents("wo.submitted");
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().aggregateId()).isEqualTo(data.workOrderId.toString());
        assertThat(payloadOf(events.getFirst())).containsEntry("technicianId", data.technicianId.toString());
    }

    @Test
    void submit_withoutTemplate_freeChecklistWithLabelsSuffices() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId))
                .thenReturn(data.snapshot("IN_PROGRESS", List.of()), data.snapshot("SUBMITTED", List.of()));
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");
        saveChecklist(freeChecklistBody("Замена фильтра", "OK"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    @Test
    void submit_storedFreeItemWithoutLabel_409() throws Exception {
        // гейт проверяет уже сохранённый результат: запись вида {id, answer} без шаблона —
        // свободный пункт без текста — больше не проходит (#183: обратная совместимость не нужна)
        when(workOrderPort.snapshot(data.workOrderId))
                .thenReturn(data.snapshot("IN_PROGRESS"), data.snapshot("SUBMITTED"));
        jdbc.update("""
                UPDATE visit SET checklist_result = '[{"id": "a1b2c3", "answer": "OK"}]'::jsonb WHERE id = ?
                """, data.visitId);
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("текст")));

        verify(workOrderPort, never()).submit(any(), any(), any());
    }

    @Test
    void submit_withoutActiveVisit_409() throws Exception {
        // чужой техник без чек-ина по этому наряду
        UUID otherVisit = jdbc.queryForObject(
                "SELECT id FROM visit WHERE id = ?", UUID.class, data.visitId);
        assertThat(otherVisit).isEqualTo(data.visitId); // визит принадлежит technician1

        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician2()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("чек-ин")));

        verify(workOrderPort, never()).submit(any(), any(), any());
    }

    @Test
    void submit_byDispatcher_forbidden403() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.dispatcher()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        verify(workOrderPort, never()).submit(any(), any(), any());
    }
}
