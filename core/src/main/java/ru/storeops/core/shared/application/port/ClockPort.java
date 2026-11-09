package ru.storeops.core.shared.application.port;

import java.time.Instant;
import java.time.ZoneOffset;

/** Port over the system clock; replaced by a fixed clock in tests for determinism. */
public interface ClockPort {

    Instant now();

    ZoneOffset zone();
}
