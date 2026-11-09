package ru.storeops.core.testsupport;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Test clock installed in every integration test context; advance it explicitly:
 *
 * <pre>{@code
 * @Autowired ClockPort clock;   // actually the shared FixedClock instance
 * ((FixedClock) clock).advance(Duration.ofMinutes(30));
 * }</pre>
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestClockConfiguration {

    public static final FixedClock CLOCK = FixedClock.at("2026-11-09T10:00:00Z");

    @Bean
    @Primary
    ClockPort fixedClock() {
        return CLOCK;
    }
}
