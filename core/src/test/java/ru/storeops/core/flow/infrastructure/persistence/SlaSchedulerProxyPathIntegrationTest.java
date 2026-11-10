package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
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
 *
 * <p>storeops.jobs.enabled=true поднимает и реальный фоновый @Scheduled-тик этого же
 * шедулера: SKIP LOCKED может отдать строку таймера ему, тогда собственный check()
 * пропускает её, а COMMIT фонового тика появляется для читателя с задержкой — разовый
 * check() + ассерт давали флейм «ACTIVE вместо BREACHED» (#9). Ассерты выполняются
 * по сошедшемуся состоянию: {@link #awaitTimer(TimerKind, Predicate, String)} повторяет
 * check() и чтение до целевого статуса с таймаут-границей.
 */
@SpringBootTest(properties = "storeops.jobs.enabled=true")
class SlaSchedulerProxyPathIntegrationTest extends AbstractIntegrationTest {

    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(100);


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

    @Test
    void schedulerProxyPath_breachAndEscalate_arePersisted() {
        SlaTimer timer = SlaTimer.schedule(workOrderId, TimerKind.REACTION,
                clock.now().minusSeconds(60), clock.now());
        timerRepository.save(timer);

        SlaTimer afterBreach = awaitTimer(TimerKind.REACTION,
                t -> t.status() == SlaTimerStatus.BREACHED && t.escalatedLevel() == 1,
                "BREACHED/уровень 1");
        assertThat(afterBreach.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(afterBreach.escalatedLevel()).isEqualTo(1);
        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
        Boolean flag = jdbc.queryForObject(
                "SELECT reaction_breached FROM work_order WHERE id = ?", Boolean.class, workOrderId);
        assertThat(flag).isTrue();

        ((FixedClock) clock).advance(Duration.ofHours(2).plusSeconds(1));
        SlaTimer afterEscalation = awaitTimer(TimerKind.REACTION,
                t -> t.status() == SlaTimerStatus.BREACHED && t.escalatedLevel() == 2,
                "BREACHED/уровень 2");
        assertThat(afterEscalation.escalatedLevel()).isEqualTo(2);
        assertThat(eventCounts()).containsEntry("wo.sla_escalated", 1L);
    }

    @Test
    void schedulerProxyPath_repeatedCheckIsIdempotent() {
        SlaTimer timer = SlaTimer.schedule(workOrderId, TimerKind.RESOLUTION,
                clock.now().minusSeconds(30), clock.now());
        timerRepository.save(timer);

        awaitTimer(TimerKind.RESOLUTION,
                t -> t.status() == SlaTimerStatus.BREACHED && t.escalatedLevel() == 1,
                "BREACHED/уровень 1");
        scheduler().check(); // повторный прогон уже нарушенного таймера не дублирует breach

        assertThat(eventCounts()).containsEntry("wo.sla_breached", 1L);
        SlaTimer after = timerRepository
                .findByWorkOrderIdAndKind(workOrderId, TimerKind.RESOLUTION).orElseThrow();
        assertThat(after.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(after.escalatedLevel()).isEqualTo(1);
    }

    /**
     * Детерминированное ожидание целевого состояния таймера: каждый круг повторяет
     * check() (тот же путь, что из @Scheduled — прокси бина, транзакция) и читает
     * состояние. Нужно из-за параллельного фонового тика: SKIP LOCKED может отдать
     * таймер ему — тогда собственный check() пропускает строку, а COMMIT появляется
     * у читателя с задержкой (#9).
     */
    private SlaTimer awaitTimer(TimerKind kind, Predicate<SlaTimer> ready, String expectation) {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (true) {
            scheduler().check();
            SlaTimer timer = timerRepository
                    .findByWorkOrderIdAndKind(workOrderId, kind).orElseThrow();
            if (ready.test(timer)) {
                return timer;
            }
            if (System.nanoTime() > deadline) {
                fail(("Таймер %s не достиг состояния %s за %s: status=%s, escalatedLevel=%d, события=%s")
                        .formatted(kind, expectation, AWAIT_TIMEOUT, timer.status(),
                                timer.escalatedLevel(), eventCounts()));
            }
            sleep(POLL_INTERVAL);
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            fail("Ожидание состояния таймера прервано");
        }
    }
}
