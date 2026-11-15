package ru.storeops.core.seed;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import ru.storeops.core.testsupport.SharedPostgres;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверка применения V1 + V200__demo_seed.sql на СВЕЖЕЙ изолированной БД
 * (storeops_seed в общем контейнере): миграции применяются заново, данные не
 * затронуты cleanup'ами других тестов.
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
class SeedIntegrationTest {

    @DynamicPropertySource
    static void isolatedSeedDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", SharedPostgres::seedDatabaseJdbcUrl);
        registry.add("spring.datasource.username", SharedPostgres.instance()::getUsername);
        registry.add("spring.datasource.password", SharedPostgres.instance()::getPassword);
    }

    /** Демо-WO: a0000000-...-01..05 (см. шапку V200__demo_seed.sql). UUID, а не String — JdbcTemplate биндит типом. */
    private static final java.util.UUID WO_NEW = java.util.UUID.fromString("a0000000-0000-0000-0000-000000000001");
    private static final java.util.UUID WO_ASSIGNED = java.util.UUID.fromString("a0000000-0000-0000-0000-000000000002");
    private static final java.util.UUID WO_SUBMITTED = java.util.UUID.fromString("a0000000-0000-0000-0000-000000000003");
    private static final java.util.UUID WO_ACCEPTED = java.util.UUID.fromString("a0000000-0000-0000-0000-000000000004");
    private static final java.util.UUID WO_CLOSED = java.util.UUID.fromString("a0000000-0000-0000-0000-000000000005");

    @Autowired
    private JdbcTemplate jdbc;

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private String string(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    @Test
    void seed_directoryCountsMatchDemoScenario() {
        assertThat(count("SELECT count(*) FROM network")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM service_zone")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM store")).isEqualTo(12);
        assertThat(count("SELECT count(*) FROM equipment")).isEqualTo(32);
        assertThat(count("SELECT count(*) FROM sensor")).isEqualTo(16);
        assertThat(count("SELECT count(*) FROM sla_policy")).isEqualTo(4);
        assertThat(count("SELECT count(*) FROM contractor")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM pm_plan")).isEqualTo(2);
        // По 4 магазина на каждую сеть
        List<Long> perNetwork = jdbc.queryForList(
                "SELECT count(*) FROM store GROUP BY network_id ORDER BY count(*)", Long.class);
        assertThat(perNetwork).containsExactly(4L, 4L, 4L);
    }

    @Test
    void seed_contractsCoverAllNetworksAndZones() {
        // 3 подрядчика, 5 ACTIVE-договоров, 10 связей договор-зона
        assertThat(count("SELECT count(*) FROM contractor")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM contract WHERE status = 'ACTIVE'")).isEqualTo(5);
        assertThat(count("SELECT count(*) FROM contract_zone")).isEqualTo(10);
        // Ни один демо-магазин не выпадает из покрытия: для каждой пары
        // (сеть магазина, зона магазина) существует ACTIVE-договор с этой зоной
        Long uncovered = jdbc.queryForObject("""
                SELECT count(*) FROM store s
                WHERE NOT EXISTS (
                    SELECT 1 FROM contract c
                    JOIN contract_zone cz ON cz.contract_id = c.id
                    WHERE c.network_id = s.network_id
                      AND c.status = 'ACTIVE'
                      AND cz.service_zone_id = s.service_zone_id
                )
                """, Long.class);
        assertThat(uncovered).isZero();
    }

    @Test
    void seed_usersAllRolesWithDemoPasswordHash() {
        assertThat(count("SELECT count(*) FROM app_user")).isEqualTo(20);
        assertThat(count("SELECT count(*) FROM app_user_role")).isEqualTo(20);
        // Все 7 ролей системы представлены
        Set<String> roles = jdbc.queryForList("SELECT DISTINCT role FROM app_user_role", String.class)
                .stream().collect(Collectors.toSet());
        assertThat(roles).containsExactlyInAnyOrder(
                "DISPATCHER", "OPERATIONS_HEAD", "NETWORK_MANAGER", "STORE_DIRECTOR",
                "CONTRACTOR_MANAGER", "TECHNICIAN", "ADMIN");
        // Единый демо-пароль: хеш не пуст и это bcrypt ($2…)
        List<Map<String, Object>> hashes =
                jdbc.queryForList("SELECT username, password_hash FROM app_user");
        assertThat(hashes).hasSize(20);
        for (Map<String, Object> row : hashes) {
            String hash = (String) row.get("password_hash");
            assertThat(hash).as("password_hash пользователя %s", row.get("username"))
                    .isNotBlank()
                    .startsWith("$2");
        }
        // Скоупы: network_manager по своей сети, store_director по магазину,
        // contractor_manager/technician по подрядчику
        assertThat(count("SELECT count(*) FROM app_user u JOIN app_user_role r ON r.user_id = u.id " +
                "WHERE r.role = 'NETWORK_MANAGER' AND u.network_id IS NULL")).isZero();
        assertThat(count("SELECT count(*) FROM app_user u JOIN app_user_role r ON r.user_id = u.id " +
                "WHERE r.role = 'STORE_DIRECTOR' AND u.store_id IS NULL")).isZero();
        assertThat(count("SELECT count(*) FROM app_user u JOIN app_user_role r ON r.user_id = u.id " +
                "WHERE r.role IN ('CONTRACTOR_MANAGER', 'TECHNICIAN') AND (u.contractor_id IS NULL OR u.network_id IS NOT NULL OR u.store_id IS NOT NULL)"))
                .isZero();
    }

    @Test
    void seed_demoWorkOrdersHaveCorrectStatuses() {
        assertThat(string("SELECT status FROM work_order WHERE id = ?", WO_NEW)).isEqualTo("NEW");
        assertThat(string("SELECT status FROM work_order WHERE id = ?", WO_ASSIGNED)).isEqualTo("ASSIGNED");
        assertThat(string("SELECT status FROM work_order WHERE id = ?", WO_SUBMITTED)).isEqualTo("SUBMITTED");
        assertThat(string("SELECT status FROM work_order WHERE id = ?", WO_ACCEPTED)).isEqualTo("ACCEPTED");
        assertThat(string("SELECT status FROM work_order WHERE id = ?", WO_CLOSED)).isEqualTo("CLOSED");
        // Номера продолжают sequence, формат WO-YYYY-NNNNNN
        List<String> numbers = jdbc.queryForList(
                "SELECT number FROM work_order WHERE id IN (?, ?, ?, ?, ?) ORDER BY created_at",
                String.class, WO_NEW, WO_ASSIGNED, WO_SUBMITTED, WO_ACCEPTED, WO_CLOSED);
        assertThat(numbers).hasSize(5);
        for (String number : numbers) {
            assertThat(number).matches("WO-\\d{4}-\\d{6}");
        }
    }

    @Test
    void seed_demoWorkOrderAssignmentsAreConsistent() {
        // NEW — без исполнителя
        assertThat(count("SELECT count(*) FROM work_order WHERE id = ? " +
                "AND contractor_id IS NULL AND technician_id IS NULL", WO_NEW)).isEqualTo(1);
        // ASSIGNED — есть подрядчик и техник, дедлайны выставлены
        assertThat(count("SELECT count(*) FROM work_order WHERE id = ? " +
                "AND contractor_id IS NOT NULL AND technician_id IS NOT NULL " +
                "AND reaction_deadline IS NOT NULL AND arrival_deadline IS NOT NULL AND resolution_deadline IS NOT NULL",
                WO_ASSIGNED)).isEqualTo(1);
        // SUBMITTED/ACCEPTED/CLOSED — с визитом, чек-листом и историей статусов
        for (java.util.UUID woId : List.of(WO_SUBMITTED, WO_ACCEPTED, WO_CLOSED)) {
            assertThat(count("SELECT count(*) FROM visit WHERE work_order_id = ? " +
                    "AND status = 'COMPLETED' AND checklist_result IS NOT NULL", woId))
                    .as("визит наряда %s", woId).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM wo_status_history WHERE work_order_id = ?", woId))
                    .as("история наряда %s", woId).isGreaterThanOrEqualTo(3);
        }
    }

    @Test
    void seed_slaTimersActiveForAssignedWorkOrder() {
        // Для ASSIGNED: три ACTIVE-таймера (REACTION/ARRIVAL/RESOLUTION), дедлайны в будущем
        List<Map<String, Object>> timers = jdbc.queryForList(
                "SELECT kind, due_at FROM sla_timer WHERE work_order_id = ? AND status = 'ACTIVE'", WO_ASSIGNED);
        assertThat(timers).hasSize(3);
        assertThat(timers.stream().map(t -> t.get("kind")))
                .containsExactlyInAnyOrder("REACTION", "ARRIVAL", "RESOLUTION");
        for (Map<String, Object> timer : timers) {
            assertThat(timer.get("due_at")).as("due_at таймера %s", timer.get("kind")).isNotNull();
        }
        Long futureDeadlines = jdbc.queryForObject(
                "SELECT count(*) FROM sla_timer WHERE work_order_id = ? AND status = 'ACTIVE' AND due_at > now()",
                Long.class, WO_ASSIGNED);
        assertThat(futureDeadlines).isEqualTo(3);
        // WO в NEW — таймеров ещё нет (стартуют при назначении)
        assertThat(count("SELECT count(*) FROM sla_timer WHERE work_order_id = ?", WO_NEW)).isZero();
    }

    @Test
    void seed_actsForAcceptedAndClosedWorkOrders() {
        // ACCEPTED -> акт DRAFT
        String acceptedActStatus = string(
                "SELECT a.status FROM act a WHERE a.work_order_id = ?", WO_ACCEPTED);
        assertThat(acceptedActStatus).isEqualTo("DRAFT");
        // CLOSED -> акт CONFIRMED
        String closedActStatus = string(
                "SELECT a.status FROM act a WHERE a.work_order_id = ?", WO_CLOSED);
        assertThat(closedActStatus).isEqualTo("CONFIRMED");
        // Номер акта — формат ACT-YYYY-NNNNNN
        String actNumber = string("SELECT number FROM act WHERE work_order_id = ?", WO_CLOSED);
        assertThat(actNumber).matches("ACT-\\d{4}-\\d{6}");
        // Приёмки под обоими актами есть
        assertThat(count("SELECT count(*) FROM acceptance WHERE work_order_id = ? AND decision = 'ACCEPTED'", WO_ACCEPTED))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM acceptance WHERE work_order_id = ? AND decision = 'ACCEPTED'", WO_CLOSED))
                .isEqualTo(1);
        // Скоуп акта (V130) заполнен из наряда
        assertThat(count("SELECT count(*) FROM act a JOIN work_order w ON w.id = a.work_order_id " +
                "WHERE a.network_id = w.network_id AND a.contractor_id = w.contractor_id AND a.store_id = w.store_id"))
                .isEqualTo(2);
    }
}
