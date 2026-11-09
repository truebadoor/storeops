package ru.storeops.core.shared.infrastructure.config;

import java.time.Instant;
import java.time.ZoneOffset;
import ru.storeops.core.shared.application.port.ClockPort;

/** Production clock (UTC). Replaced by {@code FixedClock} in tests. */
public record SystemClock() implements ClockPort {

    @Override
    public Instant now() {
        return Instant.now();
    }

    @Override
    public ZoneOffset zone() {
        return ZoneOffset.UTC;
    }
}
