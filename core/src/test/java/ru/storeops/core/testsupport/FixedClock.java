package ru.storeops.core.testsupport;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Mutable clock for deterministic time-dependent tests (SLA timers, deadlines).
 *
 * <p>Registered as the {@link ClockPort} bean in the test profile via
 * {@code testsupport.TestClockConfiguration}; advance it explicitly inside tests.
 */
public class FixedClock implements ClockPort {

    private Instant now;

    public FixedClock(Instant start) {
        this.now = start;
    }

    public static FixedClock at(String isoInstant) {
        return new FixedClock(Instant.parse(isoInstant));
    }

    public FixedClock advance(Duration duration) {
        now = now.plus(duration);
        return this;
    }

    public void set(Instant instant) {
        this.now = instant;
    }

    @Override
    public Instant now() {
        return now;
    }

    @Override
    public ZoneOffset zone() {
        return ZoneOffset.UTC;
    }
}
