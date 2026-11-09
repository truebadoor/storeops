package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;
import ru.storeops.core.flow.support.FlowTestDataSeeder;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.FixedClock;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * SlaTimerPoller.tick(): нарушение на границе due_at, идемпотентность повтора,
 * нетронутые MET/CANCELLED/not-due таймеры, эскалация уровня 2 ровно один раз,
 * wo.sla_breached/wo.sla_escalated в outbox (публикует ops через WorkOrderPort).
 */
class SlaTimerPollerIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    SlaTimerRepository timerRepository;

    @Autowired
    OutboxRecordRepository outboxRepository;

    @Autowired
    WorkOrderPort workOrderPort;

    @Autowired
    ClockPort clock;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    TransactionTemplate tx;
    SlaTimerPoller poller;
    UUID workOrderId;

    /** База общего FixedClock: каждый тест начинается с одной и той же точки времени. */
    private static final Instant BASE = Instant.parse("2026-11-09T10:00:00Z");

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        poller = new SlaTimerPoller(timerRepository, workOrderPort, clock, Duration.ofHours(2));
        var data = FlowTestDataSeeder.seed(jdbc);
        workOrderId = data.workOrderId();
        // герметичность: таймеры/уведомления прежних тестов и накопленный сдвиг часов не мешают
        jdbc.update("DELETE FROM sla_timer");
        jdbc.update("DELETE FROM notification");
        outboxRepository.deleteAll();
        ((FixedClock) clock).set(BASE);
    }

    private SlaTimer scheduleActive(TimerKind kind, Instant dueAt) {
        SlaTimer timer = SlaTimer.schedule(workOrderId, kind, dueAt, clock.now());
        return timerRepository.save(timer);
    }

    private List<OutboxRecord> outboxEvents() {
        return outboxRepository.findAll();
    }

    private Map<String, Long> eventCounts() {
        return outboxEvents().stream()
                .collect(Collectors.groupingBy(OutboxRecord::eventType, Collectors.counting()));
    }

    @Test
    void dueTimer_isBreachedOnTick_andEventInOutbox() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.REACTION, fixed.now().minusSeconds(300));

        tx.executeWithoutResult(s -> poller.tick());

        SlaTimer timer = timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION).orElseThrow();
        assertThat(timer.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(timer.breachedAt()).isEqualTo(fixed.now());
        assertThat(timer.escalatedLevel()).isEqualTo(1);

        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
        // флаг наряда выставлен ops (reaction_breached)
        Boolean flag = jdbc.queryForObject(
                "SELECT reaction_breached FROM work_order WHERE id = ?", Boolean.class, workOrderId);
        assertThat(flag).isTrue();
    }

    @Test
    void breach_boundaryIsInclusive_dueAtEqualsNow() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.ARRIVAL, fixed.now()); // due_at == now → нарушение

        tx.executeWithoutResult(s -> poller.tick());

        SlaTimer timer = timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.ARRIVAL).orElseThrow();
        assertThat(timer.status()).isEqualTo(SlaTimerStatus.BREACHED);
    }

    @Test
    void notDueOrClosedTimers_areNotTouched() {
        FixedClock fixed = (FixedClock) clock;
        SlaTimer notDue = scheduleActive(TimerKind.REACTION, fixed.now().plusSeconds(3600));
        SlaTimer met = scheduleActive(TimerKind.ARRIVAL, fixed.now().minusSeconds(60));
        met.markMet();
        met = timerRepository.save(met);
        SlaTimer cancelled = scheduleActive(TimerKind.RESOLUTION, fixed.now().minusSeconds(60));
        cancelled.cancel();
        cancelled = timerRepository.save(cancelled);

        tx.executeWithoutResult(s -> poller.tick());

        assertThat(timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION).orElseThrow().status())
                .isEqualTo(SlaTimerStatus.ACTIVE);
        assertThat(timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.ARRIVAL).orElseThrow().status())
                .isEqualTo(SlaTimerStatus.MET);
        assertThat(timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.RESOLUTION).orElseThrow().status())
                .isEqualTo(SlaTimerStatus.CANCELLED);
        assertThat(eventCounts()).doesNotContainKey("wo.sla_breached");
    }

    @Test
    void repeatedTick_doesNotDuplicateBreach() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.REACTION, fixed.now().minusSeconds(300));

        tx.executeWithoutResult(s -> poller.tick());
        tx.executeWithoutResult(s -> poller.tick());

        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
    }

    @Test
    void escalation_toLevelTwoExactlyOnce_afterThreshold() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.RESOLUTION, fixed.now().minusSeconds(60));
        tx.executeWithoutResult(s -> poller.tick()); // breach, level 1
        assertThat(eventCounts()).doesNotContainKey("wo.sla_escalated");

        // до порога (2ч) — эскалации нет
        fixed.advance(Duration.ofHours(1));
        tx.executeWithoutResult(s -> poller.tick());
        assertThat(eventCounts()).doesNotContainKey("wo.sla_escalated");

        // за порогом — эскалация ровно один раз
        fixed.advance(Duration.ofHours(1).plusSeconds(1));
        tx.executeWithoutResult(s -> poller.tick());
        tx.executeWithoutResult(s -> poller.tick());

        assertThat(eventCounts()).containsEntry("wo.sla_escalated", 1L);
        SlaTimer timer = timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.RESOLUTION).orElseThrow();
        assertThat(timer.escalatedLevel()).isEqualTo(2);
        assertThat(timer.status()).isEqualTo(SlaTimerStatus.BREACHED);
    }

    @Test
    void escalation_differentTimersEscalateIndependently() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.REACTION, fixed.now().minusSeconds(10));
        scheduleActive(TimerKind.ARRIVAL, fixed.now().minusSeconds(10));
        tx.executeWithoutResult(s -> poller.tick());

        fixed.advance(Duration.ofHours(2).plusSeconds(5));
        tx.executeWithoutResult(s -> poller.tick());

        assertThat(eventCounts()).containsEntry("wo.sla_escalated", 2L);
    }

    @Test
    void escalation_eventPayloadCarriesLevelAndKind() {
        FixedClock fixed = (FixedClock) clock;
        scheduleActive(TimerKind.REACTION, fixed.now().minusSeconds(10));
        tx.executeWithoutResult(s -> poller.tick());
        fixed.advance(Duration.ofHours(3));
        tx.executeWithoutResult(s -> poller.tick());

        OutboxRecord escalated = outboxEvents().stream()
                .filter(r -> r.eventType().equals("wo.sla_escalated"))
                .findFirst().orElseThrow();
        assertThat(escalated.aggregateId()).isEqualTo(workOrderId.toString());
        // payload outbox-записи — конверт; данные события — во вложенном "payload"
        @SuppressWarnings("unchecked")
        Map<String, Object> eventPayload = (Map<String, Object>) escalated.payload().get("payload");
        assertThat(eventPayload).containsEntry("timerKind", "REACTION");
        assertThat(eventPayload).containsEntry("level", 2);
    }
}
