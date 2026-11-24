package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import ru.storeops.core.shared.domain.Role;

/** Visit execution E2E: photos + attachment ACL, checklist validation, part consumption. */
class VisitWorkE2ETest extends FulfillmentE2EBase {

    @BeforeEach
    void setUpActiveVisit() {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));
        data.insertVisit(data.visitId, data.workOrderId, data.technicianId, "IN_PROGRESS");
    }

    private String uploadPhoto(UUID visitId, String kind,
                               ru.storeops.core.shared.application.port.CurrentUser user,
                               String fileName, byte[] content) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/visits/{visitId}/photos", visitId)
                        .file(new MockMultipartFile("file", fileName, "image/jpeg", content))
                        .param("kind", kind)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.kind").value(kind))
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length))
                .andExpect(jsonPath("$.downloadUrl").exists())
                .andReturn();
        return jsonString(result, "id");
    }

    @Test
    void uploadPhoto_savesAttachmentAndStoresFile() throws Exception {
        byte[] content = "photo-bytes".getBytes(StandardCharsets.UTF_8);

        String attachmentId = uploadPhoto(data.visitId, "PHOTO_BEFORE", data.technician(),
                "before.jpg", content);

        UUID attachmentUuid = UUID.fromString(attachmentId);
        var stored = jdbc.queryForMap(
                "SELECT kind, storage_key, content_type, size_bytes, work_order_id, visit_id FROM attachment WHERE id = ?",
                attachmentUuid);
        assertThat(stored.get("kind")).isEqualTo("PHOTO_BEFORE");
        assertThat(stored.get("content_type")).isEqualTo("image/jpeg");
        assertThat(((Number) stored.get("size_bytes")).longValue()).isEqualTo(content.length);
        assertThat(stored.get("work_order_id")).isEqualTo(data.workOrderId);
        assertThat(stored.get("visit_id")).isEqualTo(data.visitId);

        // файл реально записан через StoragePort и читается обратно
        var downloaded = mockMvc.perform(get("/api/attachments/{id}", attachmentId)
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(downloaded.getResponse().getContentAsByteArray()).isEqualTo(content);
        assertThat(downloaded.getResponse().getContentType()).contains("image/jpeg");
    }

    @Test
    void uploadPhoto_malformedMultipartBody_badRequest400_not500() throws Exception {
        // #218: браузерный fetch с некорректным multipart-телом падал на
        // servlet-парсинге generic 500 ДО контроллера; MultipartException-хендлер
        // возвращает честную 400 problem с подсказкой по частям
        mockMvc.perform(post("/api/visits/{visitId}/photos", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .header("Content-Type", "multipart/form-data; boundary=broken")
                        .content("--broken\r\nnot-a-valid-multipart-body\r\n"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(
                        "Некорректное multipart-тело запроса (ожидаются части file, kind, clientOperationId)"));
    }

    @Test
    void uploadPhoto_documentKind_rejected400() throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", data.visitId)
                        .file(new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{1}))
                        .param("kind", "DOCUMENT")
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadPhoto_unknownKind_rejected400() throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", data.visitId)
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", "SELFIE")
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadPhoto_foreignTechnician_forbidden403() throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", data.visitId)
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", "PHOTO_BEFORE")
                        .header("Authorization", bearer(data.technician2())))
                .andExpect(status().isForbidden());
    }

    @Test
    void uploadPhoto_afterVisitCompleted_conflict409() throws Exception {
        data.insertVisit(UUID.randomUUID(), data.workOrderId, data.technicianId, "COMPLETED");
        // visitId в тесте остаётся активным — второй (завершённый) визит проверяем отдельным id
        UUID completedVisit = jdbc.queryForObject(
                "SELECT id FROM visit WHERE status = 'COMPLETED'", UUID.class);

        mockMvc.perform(multipart("/api/visits/{visitId}/photos", completedVisit)
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", "PHOTO_BEFORE")
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isConflict());
    }

    @Test
    void attachmentDownload_aclMatrix() throws Exception {
        byte[] content = new byte[]{1, 2, 3, 4};
        String attachmentId = uploadPhoto(data.visitId, "PHOTO_AFTER", data.technician(),
                "after.jpg", content);

        // допускаются: автор-техник, служебные роли, свой подрядчик, директор магазина наряда
        for (var allowed : List.of(data.technician(), data.dispatcher(), data.admin(),
                data.contractorManager(), data.director())) {
            mockMvc.perform(get("/api/attachments/{id}", attachmentId)
                            .header("Authorization", bearer(allowed)))
                    .andExpect(status().isOk());
        }

        // запрещены: чужой техник, чужой подрядчик, менеджер сети (ACL-контракт вложений)
        for (var denied : List.of(data.technician2(), data.contractorManager2(), data.networkManager())) {
            mockMvc.perform(get("/api/attachments/{id}", attachmentId)
                            .header("Authorization", bearer(denied)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void attachmentDownload_missing_404() throws Exception {
        mockMvc.perform(get("/api/attachments/{id}", UUID.randomUUID())
                        .header("Authorization", bearer(data.admin())))
                .andExpect(status().isNotFound());
    }

    @Test
    void saveChecklist_ok_storesJsonbAndReturnsVisitView() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS",
                List.of(Map.of("id", "c1", "question", "Вопрос 1"),
                        Map.of("id", "c2", "question", "Вопрос 2"))));

        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checklistBody("c1", "OK", "c2", "FAIL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(data.visitId.toString()))
                .andExpect(jsonPath("$.checklistResult.length()").value(2))
                .andExpect(jsonPath("$.checklistResult[0].answer").value("OK"))
                // пункт шаблона хранится без подписи — текст берётся из шаблона наряда
                .andExpect(jsonPath("$.checklistResult[0].label").doesNotExist());

        String checklist = jdbc.queryForObject(
                "SELECT checklist_result::text FROM visit WHERE id = ?", String.class, data.visitId);
        assertThat(checklist).contains("\"c1\"").contains("\"FAIL\"").contains("\"c2\"").doesNotContain("label");
    }

    @Test
    void saveChecklist_freeItems_storesLabelWithoutId() throws Exception {
        // инцидентный наряд: шаблона нет — пункты свободные, текст хранится и возвращается (#183)
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [{"label": "Замена фильтра", "answer": "OK"},
                                           {"label": "Проверка температуры", "answer": "FAIL", "comment": "+12°C"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checklistResult.length()").value(2))
                .andExpect(jsonPath("$.checklistResult[0].label").value("Замена фильтра"))
                .andExpect(jsonPath("$.checklistResult[0].answer").value("OK"))
                .andExpect(jsonPath("$.checklistResult[0].id").doesNotExist())
                .andExpect(jsonPath("$.checklistResult[1].comment").value("+12°C"));

        String checklist = jdbc.queryForObject(
                "SELECT checklist_result::text FROM visit WHERE id = ?", String.class, data.visitId);
        assertThat(checklist).contains("\"label\"").doesNotContain("\"id\"");
    }

    @Test
    void saveChecklist_freeItem_withoutLabel_400() throws Exception {
        saveChecklistExpect400(data.visitId, data.technician(),
                "{\"items\": [{\"answer\": \"OK\"}]}", "текст");
    }

    @Test
    void saveChecklist_freeItem_blankLabel_400() throws Exception {
        saveChecklistExpect400(data.visitId, data.technician(),
                freeChecklistBody("   ", "OK"), "текст");
    }

    @Test
    void saveChecklist_freeItem_withId_400() throws Exception {
        // ровно одно из двух: свободный пункт идёт текстом, id при отсутствии шаблона — ошибка контракта
        saveChecklistExpect400(data.visitId, data.technician(),
                "{\"items\": [{\"id\": \"a1b2c3\", \"label\": \"Замена фильтра\", \"answer\": \"OK\"}]}", "id");
    }

    @Test
    void saveChecklist_labelTooLong_400() throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"label\": \"" + "я".repeat(201) + "\", \"answer\": \"OK\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value(
                        org.hamcrest.Matchers.containsString("items[0].label")));
    }

    @Test
    void saveChecklist_templateItem_withLabel_400() throws Exception {
        // при шаблоне подпись — только из шаблона; своя подпись у пункта шаблона недопустима
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS",
                List.of(Map.of("id", "c1"))));

        saveChecklistExpect400(data.visitId, data.technician(),
                "{\"items\": [{\"id\": \"c1\", \"label\": \"Своя подпись\", \"answer\": \"OK\"}]}", "label");
    }

    @Test
    void saveChecklist_incompleteAgainstTemplate_400() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS",
                List.of(Map.of("id", "c1"), Map.of("id", "c2"))));

        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checklistBody("c1", "OK")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("c2")));

        // сохранение не произошло
        Integer saved = jdbc.queryForObject(
                "SELECT count(checklist_result) FROM visit WHERE id = ?", Integer.class, data.visitId);
        assertThat(saved).isZero();
    }

    @Test
    void saveChecklist_unknownItem_400() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS",
                List.of(Map.of("id", "c1"))));

        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checklistBody("c1", "OK", "c99", "NA")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("вне шаблона")));
    }

    @Test
    void saveChecklist_empty_400() throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": []}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void saveChecklist_invalidAnswer_400() throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(freeChecklistBody("Замена фильтра", "MAYBE")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void saveChecklist_foreignTechnician_403() throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", data.visitId)
                        .header("Authorization", bearer(data.technician2()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(freeChecklistBody("Замена фильтра", "OK")))
                .andExpect(status().isForbidden());
    }

    @Test
    void addPart_createsRecordWithDefaultUnit() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/visits/{visitId}/parts", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Фильтр-патрон", "partCode": "FLT-12", "quantity": 2,
                                 "unitPrice": 450.00, "comment": "Замена по регламенту"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Фильтр-патрон"))
                .andExpect(jsonPath("$.unit").value("шт"))
                .andExpect(jsonPath("$.workOrderId").value(data.workOrderId.toString()))
                .andExpect(jsonPath("$.recordedBy").value(data.technicianId.toString()))
                .andReturn();

        String partId = jsonString(result, "id");
        var row = jdbc.queryForMap("SELECT name, quantity, unit, recorded_by FROM part_consumption WHERE id = ?",
                UUID.fromString(partId));
        assertThat(row.get("name")).isEqualTo("Фильтр-патрон");
        assertThat(row.get("unit")).isEqualTo("шт");
        assertThat(row.get("recorded_by")).isEqualTo(data.technicianId);
    }

    @Test
    void addPart_zeroQuantity_400() throws Exception {
        mockMvc.perform(post("/api/visits/{visitId}/parts", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Масло\", \"quantity\": 0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addPart_negativeQuantity_400() throws Exception {
        mockMvc.perform(post("/api/visits/{visitId}/parts", data.visitId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Масло\", \"quantity\": -1.5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deletePart_byAuthor_204() throws Exception {
        UUID partId = seedPart(data.technicianId);

        mockMvc.perform(delete("/api/parts/{id}", partId)
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isNoContent());

        Integer remaining = jdbc.queryForObject(
                "SELECT count(*) FROM part_consumption WHERE id = ?", Integer.class, partId);
        assertThat(remaining).isZero();
    }

    @Test
    void deletePart_byForeignTechnician_403() throws Exception {
        UUID partId = seedPart(data.technicianId);

        mockMvc.perform(delete("/api/parts/{id}", partId)
                        .header("Authorization", bearer(data.technician2())))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletePart_byDispatcher_204() throws Exception {
        UUID partId = seedPart(data.technicianId);

        mockMvc.perform(delete("/api/parts/{id}", partId)
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isNoContent());
    }

    @Test
    void deletePart_afterSubmit_conflict409() throws Exception {
        UUID partId = seedPart(data.technicianId);
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("SUBMITTED"));

        mockMvc.perform(delete("/api/parts/{id}", partId)
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("сдан")));
    }

    @Test
    void deletePart_unknown_404() throws Exception {
        mockMvc.perform(delete("/api/parts/{id}", UUID.randomUUID())
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isNotFound());
    }

    @Test
    void uploadPhoto_unknownVisit_404() throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", UUID.randomUUID())
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", "PHOTO_BEFORE")
                        .header("Authorization", bearer(data.technician())))
                .andExpect(status().isNotFound());
    }

    private UUID seedPart(UUID recordedBy) {
        UUID partId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO part_consumption (id, work_order_id, name, quantity, unit, recorded_by, created_at)
                VALUES (?, ?, 'Масло', 1, 'шт', ?, ?)
                """, partId, data.workOrderId, recordedBy, java.sql.Timestamp.from(FulfillmentTestData.NOW));
        return partId;
    }
}
