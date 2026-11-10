package ru.storeops.core.testsupport;

import java.util.concurrent.Delayed;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Future навсегда «отложенной» задачи {@link NeverSchedulingScheduler}: регистрации фиктивны, ожидание бессмысленно. */
public final class NeverScheduledFuture implements ScheduledFuture<Void> {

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
