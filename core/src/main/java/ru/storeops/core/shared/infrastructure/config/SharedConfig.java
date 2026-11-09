package ru.storeops.core.shared.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.storeops.core.shared.application.port.ClockPort;

/** Shared kernel beans. */
@Configuration
public class SharedConfig {

    @Bean
    ClockPort clockPort() {
        return new SystemClock();
    }
}
