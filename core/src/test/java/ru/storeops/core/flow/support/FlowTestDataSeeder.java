package ru.storeops.core.flow.support;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Минимальные данные для flow-интеграционных тестов: сеть, магазин, подрядчик,
 * пользователи (роль+скоуп) и наряд (для FK sla_timer и WorkOrderPort) — INSERT
 * через JdbcTemplate, таблицы V1. Ничего общего с ops-support.
 */
public final class FlowTestDataSeeder {

    public record FlowData(
            UUID networkId, UUID zoneId, UUID storeId, UUID otherStoreId,
            UUID contractorId, UUID workOrderId,
            UUID dispatcherId, UUID opsHeadId, UUID techId, UUID managerId,
            UUID directorId, UUID otherDirectorId,
            String usernamePrefix) {
    }

    private FlowTestDataSeeder() {
    }

    public static FlowData seed(JdbcTemplate jdbc) {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        UUID networkId = UUID.randomUUID();
        UUID zoneId = UUID.randomUUID();
        UUID storeId = UUID.randomUUID();
        UUID otherStoreId = UUID.randomUUID();
        UUID contractorId = UUID.randomUUID();
        UUID workOrderId = UUID.randomUUID();
        UUID dispatcherId = UUID.randomUUID();
        UUID opsHeadId = UUID.randomUUID();
        UUID techId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        UUID directorId = UUID.randomUUID();
        UUID otherDirectorId = UUID.randomUUID();

        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)", networkId, "net-" + uid, "Сеть " + uid);
        jdbc.update("INSERT INTO service_zone (id, name) VALUES (?, ?)", zoneId, "Зона " + uid);
        jdbc.update("INSERT INTO store (id, network_id, service_zone_id, code, name, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                storeId, networkId, zoneId, "s1-" + uid, "Магазин 1 " + uid);
        jdbc.update("INSERT INTO store (id, network_id, service_zone_id, code, name, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                otherStoreId, networkId, zoneId, "s2-" + uid, "Магазин 2 " + uid);
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?)", contractorId, "Подрядчик " + uid);

        insertUser(jdbc, dispatcherId, "disp-" + uid, "Диспетчер " + uid, networkId, null, null, "DISPATCHER");
        insertUser(jdbc, opsHeadId, "opsh-" + uid, "Рук. эксплуатации " + uid, null, null, null, "OPERATIONS_HEAD");
        insertUser(jdbc, techId, "tech-" + uid, "Техник " + uid, null, null, contractorId, "TECHNICIAN");
        insertUser(jdbc, managerId, "mgr-" + uid, "Менеджер " + uid, null, null, contractorId, "CONTRACTOR_MANAGER");
        insertUser(jdbc, directorId, "dir1-" + uid, "Директор 1 " + uid, networkId, storeId, null, "STORE_DIRECTOR");
        insertUser(jdbc, otherDirectorId, "dir2-" + uid, "Директор 2 " + uid, networkId, otherStoreId, null, "STORE_DIRECTOR");

        jdbc.update("""
                INSERT INTO work_order (id, number, network_id, store_id, origin, title, priority, status)
                VALUES (?, ?, ?, ?, 'INCIDENT', ?, 'HIGH', 'ASSIGNED')
                """, workOrderId, "WO-FLOW-" + uid, networkId, storeId, "Наряд для flow-тестов " + uid);

        return new FlowData(networkId, zoneId, storeId, otherStoreId, contractorId, workOrderId,
                dispatcherId, opsHeadId, techId, managerId, directorId, otherDirectorId, uid);
    }

    public static void insertUser(JdbcTemplate jdbc, UUID id, String username, String fullName,
                                  UUID networkId, UUID storeId, UUID contractorId, String role) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'test-hash', ?, ?, ?, ?, true)
                """, id, username, fullName, networkId, storeId, contractorId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role);
    }
}
