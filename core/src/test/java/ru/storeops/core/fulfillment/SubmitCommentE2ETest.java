package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.ops.application.port.ContractZoneLookupPort;
import ru.storeops.core.ops.application.port.NetworkStoresLookupPort;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Submit E2E с РЕАЛЬНЫМ ops-портом (#286): комментарий из команды сдачи сохраняется
 * в истории статусов перехода IN_PROGRESS → SUBMITTED — и в API
 * (GET /api/work-orders/{id}/history), и в wo_status_history.comment.
 */
@AutoConfigureMockMvc
class SubmitCommentE2ETest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenAdapter tokens;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    SlaTimerPort slaTimerPort;

    @MockitoBean
    ContractZoneLookupPort contractZoneLookupPort;

    @MockitoBean
    NetworkStoresLookupPort networkStoresLookupPort;

    FulfillmentTestData data;

    @BeforeEach
    void setUp() {
        TestClockConfiguration.CLOCK.set(Instant.parse("2026-11-09T10:00:00Z"));
        FulfillmentTestData.cleanup(jdbc);
        data = new FulfillmentTestData(jdbc);
        data.seed();
        data.insertVisit(data.visitId, data.workOrderId, data.technicianId, "IN_PROGRESS");
    }

    @Test
    void submit_withComment_storedInStatusHistory() throws Exception {
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");
        saveChecklist(freeChecklistBody("Замена фильтра", "OK"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"Заменил компрессор\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mockMvc.perform(get("/api/work-orders/{id}/history", data.workOrderId)
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fromStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].toStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].comment").value("Заменил компрессор"));

        String dbComment = jdbc.queryForObject(
                "SELECT comment FROM wo_status_history WHERE work_order_id = ? AND to_status = 'SUBMITTED'",
                String.class, data.workOrderId);
        assertThat(dbComment).isEqualTo("Заменил компрессор");
    }

    @Test
    void submit_withoutComment_historyCommentNull() throws Exception {
        uploadPhoto("PHOTO_BEFORE");
        uploadPhoto("PHOTO_AFTER");
        saveChecklist(freeChecklistBody("Замена уплотнителя", "OK"));

        mockMvc.perform(post("/api/work-orders/{id}/submit", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // jackson: default-property-inclusion non_null — null-комментарий в ответе отсутствует
        mockMvc.perform(get("/api/work-orders/{id}/history", data.workOrderId)
                        .header("Authorization", bearer(data.dispatcher())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].toStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].comment").doesNotExist());

        String dbComment = jdbc.queryForObject(
                "SELECT comment FROM wo_status_history WHERE work_order_id = ? AND to_status = 'SUBMITTED'",
                String.class, data.workOrderId);
        assertThat(dbComment).isNull();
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

    /** Тело PUT checklist со свободными пунктами (наряд без шаблона): {label, answer} — без id. */
    private String freeChecklistBody(String... labelAnswerPairs) {
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < labelAnswerPairs.length; i += 2) {
            if (!items.isEmpty()) {
                items.append(", ");
            }
            items.append("{\"label\": \"").append(labelAnswerPairs[i])
                    .append("\", \"answer\": \"").append(labelAnswerPairs[i + 1]).append("\"}");
        }
        return "{\"items\": [" + items + "]}";
    }

    private String bearer(ru.storeops.core.shared.application.port.CurrentUser user) {
        return "Bearer " + tokens.issue(user);
    }
}
