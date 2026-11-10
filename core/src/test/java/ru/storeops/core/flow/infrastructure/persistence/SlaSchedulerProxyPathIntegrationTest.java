package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Delayed;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;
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
 * <p>storeops.jobs.enabled=true регистрирует бины с @Scheduled (SlaScheduler раз в 30с,
 * OutboxScheduler раз в 2с). Раньше фоновый тик конкурировал с тестом: SKIP LOCKED отдавал
 * ему строку таймера, собственный check() пропускал её, а COMMIT фона приходил позже
 * ассерта — флейм «ACTIVE вместо BREACHED» (#9). Гонка теперь невозможна в принципе
 * (ревью #17): в контексте теста TaskScheduler подменён на no-op — @Scheduled-регистрации
 * поглощаются, фоновых исполнений нет. Шедулеры вызываются только вручную через прокси
 * бина: актор в тесте один, тесты друг на друга не влияют.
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

    @Autowired
    TaskScheduler taskScheduler;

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
        // инвариант изоляции: шедулинг контекста — no-op, фоновых тиков нет (#9)
        assertThat(taskScheduler).as("No-op TaskScheduler в контексте теста")
                .isInstanceOf(NeverSchedulingScheduler.class);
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

        // внешний вызов метода бина — тот же путь, что из @Scheduled (прокси, транзакция)
        scheduler().check();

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

    /** Поглощает @Scheduled-регистрации: бин фиксируется, фоновых исполнений нет. */
    @TestConfiguration
    static class DeterministicScheduling {

        @Bean
        TaskScheduler taskScheduler() {
            return new NeverSchedulingScheduler();
        }
    }

    /** No-op TaskScheduler: регистрации принимаются и игнорируются. */
    static final class NeverSchedulingScheduler implements TaskScheduler {

        private static final ScheduledFuture<?> IGNORED = new NeverScheduledFuture();

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
            return IGNORED;
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
            return IGNORED;
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
            return IGNORED;
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
            return IGNORED;
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration period) {
            return IGNORED;
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration period) {
            return IGNORED;
        }

        @Override
        public Clock getClock() {
            return Clock.systemUTC();
        }
    }

    /** Future навсегда «отложенной» задачи: регистрации фиктивны, ожидание бессмысленно. */
    static final class NeverScheduledFuture implements ScheduledFuture<Void> {

        @Override
        public long getDelay(TimeUnit unit) {
            return Long.MAX_VALUE;
        }

        @Override
        public int compareTo(Delayed other) {
            return 0;
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            return false;
        }

        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public boolean isDone() {
            return false;
        }

        @Override
        public Void get() {
            throw new IllegalStateException("Фоновое @Scheduled-исполнение запрещено в тестах (#9)");
        }

        @Override
        public Void get(long timeout, TimeUnit unit) {
            throw new IllegalStateException("Фоновое @Scheduled-исполнение запрещено в тестах (#9)");
        }
    }
}
