package ru.storeops.core;

import org.junit.jupiter.api.Test;
import ru.storeops.core.testsupport.AbstractIntegrationTest;

/**
 * Smoke test: the full context (Flyway + JPA + security) starts against real PostgreSQL.
 */
class CoreApplicationTests extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
    }
}
