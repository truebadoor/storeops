package ru.storeops.core.fulfillment;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecord;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;

/**
 * Base for fulfillment E2E tests: full context (Testcontainers PG), ports of neighboring
 * contexts mocked ({@link WorkOrderPort} — C-контекст, {@link StoreLookupPort} — A),
 * данные — прямыми INSERT'ами.
 */
@AutoConfigureMockMvc
public abstract class FulfillmentE2EBase extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenAdapter tokens;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    OutboxRecordRepository outboxRepository;

    @Autowired
    ObjectMapper objectMapper;

    /**
     * Мок КОНКРЕТНОГО класса (а не интерфейса WorkOrderPort): контроллер ops инжектит
     * WorkOrderService напрямую, интерфейсный мок сломал бы его инжекцию.
     */
    @MockitoBean
    ru.storeops.core.ops.application.WorkOrderService workOrderPort;

    @MockitoBean
    StoreLookupPort storeLookupPort;

    FulfillmentTestData data;

    @BeforeEach
    void fulfillmenSetUp() {
        TestClockConfiguration.CLOCK.set(Instant.parse("2026-11-09T10:00:00Z"));
        FulfillmentTestData.cleanup(jdbc);
        data = new FulfillmentTestData(jdbc);
        data.seed();
    }

    protected String bearer(CurrentUser user) {
        return "Bearer " + tokens.issue(user);
    }

    protected List<OutboxRecord> outboxEvents(String type) {
        return outboxRepository.findAll().stream()
                .filter(record -> type.equals(record.eventType()))
                .toList();
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> payloadOf(OutboxRecord record) {
        return (Map<String, Object>) record.payload().get("payload");
    }

    protected String checkInBody(double latitude, double longitude, String clientOperationId) {
        StringBuilder body = new StringBuilder()
                .append("{\"latitude\": ").append(latitude)
                .append(", \"longitude\": ").append(longitude);
        if (clientOperationId != null) {
            body.append(", \"clientOperationId\": \"").append(clientOperationId).append("\"");
        }
        return body.append("}").toString();
    }

    protected String checklistBody(String... idAnswerPairs) {
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < idAnswerPairs.length; i += 2) {
            if (!items.isEmpty()) {
                items.append(", ");
            }
            items.append("{\"id\": \"").append(idAnswerPairs[i])
                    .append("\", \"answer\": \"").append(idAnswerPairs[i + 1]).append("\"}");
        }
        return "{\"items\": [" + items + "]}";
    }

    protected UUID uuidFrom(String value) {
        return UUID.fromString(value);
    }

    /** Response body as a map (Jackson 3). */
    protected Map<String, Object> json(MvcResult result) {
        try {
            return objectMapper.readValue(result.getResponse().getContentAsString(),
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Top-level string field of the response body. */
    protected String jsonString(MvcResult result, String field) {
        Object value = json(result).get(field);
        return value == null ? null : String.valueOf(value);
    }
}
