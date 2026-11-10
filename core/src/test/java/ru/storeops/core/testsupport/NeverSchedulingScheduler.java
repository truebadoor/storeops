package ru.storeops.core.testsupport;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

/**
 * No-op {@link TaskScheduler}: @Scheduled-регистрации принимаются и поглощаются,
 * фоновых исполнений нет.
 *
 * <p>Нужен тестам с {@code storeops.jobs.enabled=true}: реальный тик @Scheduled-бина
 * конкурирует с тестом за строки (FOR UPDATE SKIP LOCKED отдаёт их фону, COMMIT приходит
 * позже ассертов — флейм #9). Подмените TaskScheduler этим классом (см.
 * {@link NoopSchedulingConfiguration}) — шедулеры вызываются только вручную, актор один.
 */
public final class NeverSchedulingScheduler implements TaskScheduler {

    private static final ScheduledFuture<?> NEVER = new NeverScheduledFuture();

    @Override
    public ScheduledFuture<?> schedule(Runnable task, Trigger trigger) {
        return NEVER;
    }

    @Override
    public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
        return NEVER;
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Instant startTime, Duration period) {
        return NEVER;
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable task, Duration period) {
        return NEVER;
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Instant startTime, Duration period) {
        return NEVER;
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable task, Duration period) {
        return NEVER;
    }

    @Override
    public Clock getClock() {
        return Clock.systemUTC();
    }
}
