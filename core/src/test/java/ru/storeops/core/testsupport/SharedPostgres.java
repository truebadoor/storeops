package ru.storeops.core.testsupport;

import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Singleton PostgreSQL container shared by all integration tests.
 *
 * <p>The container is started once per JVM and reused by every Spring test context via
 * {@link AbstractIntegrationTest}, which keeps the test suite fast and Docker usage minimal.
 */
public final class SharedPostgres {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:16-alpine")
                    .withDatabaseName("storeops")
                    .withUsername("storeops")
                    .withPassword("storeops")
                    // много Spring-контекстов в одном прогоне: пул по 10 соединений × контексты
                    .withCommand("postgres -c max_connections=300");

    static {
        POSTGRES.start();
        createIsolatedSeedDatabase();
    }

    private SharedPostgres() {
    }

    public static PostgreSQLContainer instance() {
        return POSTGRES;
    }

    /**
     * Отдельная БД для SeedIntegrationTest: Flyway применяет V1+V200 на чистой схеме,
     * тест не зависит от порядка и cleanup'ов других тестов в общей БД.
     */
    private static void createIsolatedSeedDatabase() {
        try (var connection = POSTGRES.createConnection("");
             var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE storeops_seed");
        } catch (java.sql.SQLException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("already exists")) {
                // повторное создание в том же JVM (два прогона в одной сессии) — норма
            } else {
                throw new IllegalStateException("Не удалось создать изолированную БД для seed-теста", ex);
            }
        }
    }

    /** JDBC-URL изолированной БД (flyway применяет миграции заново на чистой схеме). */
    public static String seedDatabaseJdbcUrl() {
        String url = POSTGRES.getJdbcUrl();
        return url.substring(0, url.lastIndexOf('/') + 1) + "storeops_seed";
    }
}
