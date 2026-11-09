package ru.storeops.core.identity.infrastructure.persistence;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Очистка app_user и посев справочных скоуп-сущностей (network/store/contractor)
 * в общей тестовой БД: V1 держит FK app_user→network/store/contractor, поэтому
 * пользователю со скоупом нужны реальные строки в справочниках. Соседние контексты
 * (ops/flow/fulfillment) сеют своих пользователей со ссылками из incident/work_order
 * и т.д. — удалять можно только пользователей БЕЗ FK-ссылок из других таблиц.
 */
public final class IdentityTestCleanup {

    private static final String REFERENCED_ELSEWHERE = """
            SELECT registered_by FROM incident WHERE registered_by IS NOT NULL
            UNION SELECT created_by FROM pm_plan WHERE created_by IS NOT NULL
            UNION SELECT technician_id FROM work_order WHERE technician_id IS NOT NULL
            UNION SELECT created_by FROM work_order WHERE created_by IS NOT NULL
            UNION SELECT actor_user_id FROM wo_status_history WHERE actor_user_id IS NOT NULL
            UNION SELECT technician_id FROM visit WHERE technician_id IS NOT NULL
            UNION SELECT recorded_by FROM part_consumption WHERE recorded_by IS NOT NULL
            UNION SELECT decided_by FROM acceptance WHERE decided_by IS NOT NULL
            UNION SELECT confirmed_by FROM act WHERE confirmed_by IS NOT NULL
            UNION SELECT uploaded_by FROM attachment WHERE uploaded_by IS NOT NULL
            UNION SELECT recipient_id FROM notification WHERE recipient_id IS NOT NULL
            """;

    private IdentityTestCleanup() {
    }

    /** Удаляет всех пользователей, не связанных FK-ссылками из других контекстов. */
    public static void cleanUsers(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM app_user_role WHERE user_id NOT IN (" + REFERENCED_ELSEWHERE + ")");
        jdbc.update("DELETE FROM app_user WHERE id NOT IN (" + REFERENCED_ELSEWHERE + ")");
    }

    public static void seedNetwork(JdbcTemplate jdbc, UUID id) {
        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING",
                id, "NET-" + shortCode(id), "Тестовая сеть " + shortCode(id));
    }

    public static void seedStore(JdbcTemplate jdbc, UUID id, UUID networkId) {
        jdbc.update("""
                INSERT INTO store (id, network_id, code, name) VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO NOTHING
                """, id, networkId, "S-" + shortCode(id), "Тестовый магазин " + shortCode(id));
    }

    public static void seedContractor(JdbcTemplate jdbc, UUID id) {
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?) ON CONFLICT (id) DO NOTHING",
                id, "Тестовый подрядчик " + shortCode(id));
    }

    public static UUID newNetwork(JdbcTemplate jdbc) {
        UUID id = UUID.randomUUID();
        seedNetwork(jdbc, id);
        return id;
    }

    public static UUID newStore(JdbcTemplate jdbc, UUID networkId) {
        UUID id = UUID.randomUUID();
        seedStore(jdbc, id, networkId);
        return id;
    }

    public static UUID newContractor(JdbcTemplate jdbc) {
        UUID id = UUID.randomUUID();
        seedContractor(jdbc, id);
        return id;
    }

    private static String shortCode(UUID id) {
        return id.toString().substring(0, 8);
    }
}
