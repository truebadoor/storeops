package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;
import org.springframework.boot.test.context.SpringBootTest;
import ru.storeops.core.flow.support.FlowTestDataSeeder;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.FixedClock;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Прод-путь SLA-проверки: вызов через ПРОКСИ бина SlaScheduler (тот же путь, что из
 * @Scheduled) — транзакция открывается на check(), блокировки FOR UPDATE держатся на
 * весь цикл, изменения таймеров и события ops фиксируются. Сценарий: нарушение +
 * эскалация + идемпотентность.
 */
@SpringBootTest(properties = "storeops.jobs.enabled=true")
class SlaSchedulerProxyPathIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    ObjectProvider<SlaScheduler> slaSchedulers;

    @Autowired
    SlaTimerRepository timerRepository;

    @Autowired
    OutboxRecordRepository outboxRepository;

    @Autowired
    ClockPort clock;

    @Autowired
    JdbcTemplate jdbc;

    UUID workOrderId;

    private static final Instant BASE = Instant.parse("2026-11-09T10:00:00Z");

    /** Бин существует в дефолтном контексте (storeops.jobs.enabled=true). */
    private SlaScheduler scheduler() {
        SlaScheduler scheduler = slaSchedulers.getIfAvailable();
        assertThat(scheduler).as("Бин SlaScheduler при storeops.jobs.enabled=true").isNotNull();
        return scheduler;
    }

    @BeforeEach
    void setUp() {
        var data = FlowTestDataSeeder.seed(jdbc);
        workOrderId = data.workOrderId();
        jdbc.update("DELETE FROM sla_timer");
        jdbc.update("DELETE FROM notification");
        outboxRepository.deleteAll();
        ((FixedClock) clock).set(BASE);
    }

    private Map<String, Long> eventCounts() {
        return outboxRepository.findAll().stream()
                .collect(Collectors.groupingBy(OutboxRecord::eventType, Collectors.counting()));
    }

    /** Polls timer status until it becomes BREACHED or timeout expires. */
    private void awaitBreached(Duration timeout) {
        Instant deadline = clock.now().plus(timeout);
        while (clock.now().isBefore(deadline)) {
            scheduler().check();
            SlaTimer t = timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION)
                    .orElseThrow();
            if (t.status() == SlaTimerStatus.BREACHED) {
                return;
            }
            // Небольшая пауза, чтобы не ходить в БД подряд
            try { Thread.sleep(200L); } catch (InterruptedException ignored) { return; }
        }
        // Финальная проверка на таймауте
        scheduler().check();
        SlaTimer t = timerRepository.findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION)
                .orElseThrow();
        assertThat(t.status()).isEqualTo(SlaTimerStatus.BREACHED)
                .describedAs("Timer did not transition to BREACHED within %s", timeout);
    }

    @Test
    void schedulerProxyPath_breachAndEscalate_arePersisted() {
        SlaTimer timer = SlaTimer.schedule(workOrderId, TimerKind.REACTION,
                clock.now().minusSeconds(60), clock.now());
        timerRepository.save(timer);

        // внешний вызов метода бина — тот же путь, что из @Scheduled (прокси, транзакция)
        scheduler().check();

        // Детерминированное ожидание перехода таймера в BREACHED.
        // Без этого assertion'а тест прерывистен: tick() может не успеть
        // прочитать таймер из базы/зафиксировать статус перед следующей строкой.
        awaitBreached(Duration.ofSeconds(15));

        SlaTimer afterBreach = timerRepository
                .findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION).orElseThrow();
        assertThat(afterBreach.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(afterBreach.escalatedLevel()).isEqualTo(1);
        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
        Boolean flag = jdbc.queryForObject(
                "SELECT reaction_breached FROM work_order WHERE id = ?", Boolean.class, workOrderId);
        assertThat(flag).isTrue();

        ((FixedClock) clock).advance(Duration.ofHours(2).plusSeconds(1));
        scheduler().check();
        scheduler().check();

        SlaTimer afterEscalation = timerRepository
                .findByWorkOrderIdAndKind(workOrderId, TimerKind.REACTION).orElseThrow();
        assertThat(afterEscalation.escalatedLevel()).isEqualTo(2);
        assertThat(eventCounts()).containsEntry("wo.sla_escalated", 1L);
    }

    @Test
    void schedulerProxyPath_repeatedCheckIsIdempotent() {
        SlaTimer timer = SlaTimer.schedule(workOrderId, TimerKind.RESOLUTION,
                clock.now().minusSeconds(30), clock.now());
        timerRepository.save(timer);

        scheduler().check();
        scheduler().check();

        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
        SlaTimer after = timerRepository
                .findByWorkOrderIdAndKind(workOrderId, TimerKind.RESOLUTION).orElseThrow();
        assertThat(after.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(after.escalatedLevel()).isEqualTo(1);
    }
}
