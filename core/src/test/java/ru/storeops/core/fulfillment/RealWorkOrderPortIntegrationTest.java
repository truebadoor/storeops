package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.fulfillment.application.AcceptanceService;
import ru.storeops.core.fulfillment.application.VisitService;
import ru.storeops.core.fulfillment.domain.AcceptanceDecision;
import ru.storeops.core.fulfillment.domain.ChecklistAnswer;
import ru.storeops.core.fulfillment.domain.ChecklistEntry;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Сквозной интеграционный тест с РЕАЛЬНЫМ WorkOrderPort (ops.application.WorkOrderService,
 * агент C): fulfillment-сервисы → порт ops → его persistence → общая БД.
 * Замокан только SlaTimerPort (flow порт ещё без реализации).
 */
class RealWorkOrderPortIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    VisitService visitService;

    @Autowired
    AcceptanceService acceptanceService;

    @Autowired
    WorkOrderPort workOrderPort;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    OutboxRecordRepository outboxRepository;

    @MockitoBean
    SlaTimerPort slaTimerPort;

    /** Порты, которых ещё нет у C (в полёте); на проверяемые переходы не влияют. */
    @MockitoBean
    ru.storeops.core.ops.application.port.ContractZoneLookupPort contractZoneLookupPort;

    @MockitoBean
    ru.storeops.core.ops.application.port.NetworkStoresLookupPort networkStoresLookupPort;

    FulfillmentTestData data;

    @BeforeEach
    void setUp() {
        TestClockConfiguration.CLOCK.set(Instant.parse("2026-11-09T10:00:00Z"));
        FulfillmentTestData.cleanup(jdbc);
        data = new FulfillmentTestData(jdbc);
        data.seed();
        // для чек-ина реальный порт C ожидает EN_ROUTE (IN_PROGRESS — идемпотентный no-op)
        jdbc.update("UPDATE work_order SET status = 'EN_ROUTE' WHERE id = ?", data.workOrderId);
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private void login(CurrentUser user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @Test
    void checkIn_throughRealPort_transitionsWorkOrderToInProgress() {
        login(data.technician());

        var result = visitService.checkIn(data.workOrderId, new VisitService.CheckInCommand(
                55.7512, 37.6182, "op-real-1", ru.storeops.core.fulfillment.domain.CoordinateSource.GPS, null));

        assertThat(result.created()).isTrue();
        assertThat(result.visit().geofenceOk()).isTrue();

        // реальный переход C: EN_ROUTE → IN_PROGRESS в общей БД
        String woStatus = jdbc.queryForObject(
                "SELECT status FROM work_order WHERE id = ?", String.class, data.workOrderId);
        assertThat(woStatus).isEqualTo("IN_PROGRESS");

        String visitStatus = jdbc.queryForObject(
                "SELECT status FROM visit WHERE id = ?", String.class, result.visit().id());
        assertThat(visitStatus).isEqualTo("IN_PROGRESS");
    }

    @Test
    void fullCycle_checkInSubmitAccept_throughRealPort() {
        // 1. чек-ин техником (реальный порт)
        login(data.technician());
        var checkIn = visitService.checkIn(data.workOrderId, new VisitService.CheckInCommand(
                55.7512, 37.6182, "op-real-2", ru.storeops.core.fulfillment.domain.CoordinateSource.GPS, null));

        // 2. фото до/после (реальный StoragePort)
        visitService.uploadPhoto(checkIn.visit().id(), "PHOTO_BEFORE", new VisitService.PhotoUpload(
                "before.jpg", "image/jpeg", "before".getBytes(StandardCharsets.UTF_8)));
        visitService.uploadPhoto(checkIn.visit().id(), "PHOTO_AFTER", new VisitService.PhotoUpload(
                "after.jpg", "image/jpeg", "after".getBytes(StandardCharsets.UTF_8)));

        // 3. чек-лист (шаблон у наряда отсутствует — свободные пункты идут текстом, #183)
        visitService.saveChecklist(checkIn.visit().id(), List.of(
                new ChecklistEntry(null, "Проверка конденсатора", ChecklistAnswer.OK, null),
                new ChecklistEntry(null, "Проверка уплотнителя", ChecklistAnswer.NA, "Не применимо")));

        // 4. submit через реальный порт: IN_PROGRESS → SUBMITTED
        WorkOrderSnapshot submitted = visitService.submit(data.workOrderId,
                new VisitService.SubmitCommand("Работы выполнены"));
        assertThat(submitted.status()).isEqualTo("SUBMITTED");
        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?",
                String.class, data.workOrderId)).isEqualTo("SUBMITTED");
        assertThat(jdbc.queryForObject("SELECT status FROM visit WHERE id = ?",
                String.class, checkIn.visit().id())).isEqualTo("COMPLETED");

        // 5. приёмка директором магазина через реальный порт: SUBMITTED → ACCEPTED + акт DRAFT
        login(data.director());
        WorkOrderSnapshot accepted = acceptanceService.decide(data.workOrderId,
                new AcceptanceService.DecisionCommand(AcceptanceDecision.ACCEPTED, null));
        assertThat(accepted.status()).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?",
                String.class, data.workOrderId)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT status FROM act WHERE work_order_id = ?",
                String.class, data.workOrderId)).isEqualTo("DRAFT");
        String actNumber = jdbc.queryForObject(
                "SELECT number FROM act WHERE work_order_id = ?", String.class, data.workOrderId);
        assertThat(actNumber).matches("ACT-2026-\\d{6}");

        // 6. события fulfillment в outbox
        assertThat(outboxRepository.findAll())
                .extracting(record -> record.eventType())
                .contains("wo.checkin", "wo.submitted", "act.created");
    }
}
