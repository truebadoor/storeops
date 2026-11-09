package ru.storeops.core.fulfillment;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;

/**
 * Shared fixtures for fulfillment E2E tests: network / 2 stores / 2 contractors / users /
 * a work order row (прямыми INSERT'ами — порт ops в тестах замокан).
 */
public class FulfillmentTestData {

    public static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    public final UUID networkId = UUID.randomUUID();
    public final UUID storeId = UUID.randomUUID();
    public final UUID store2Id = UUID.randomUUID();
    public final UUID contractorId = UUID.randomUUID();
    public final UUID contractor2Id = UUID.randomUUID();
    public final UUID technicianId = UUID.randomUUID();
    public final UUID technician2Id = UUID.randomUUID();
    public final UUID directorId = UUID.randomUUID();
    public final UUID director2Id = UUID.randomUUID();
    public final UUID dispatcherId = UUID.randomUUID();
    public final UUID adminId = UUID.randomUUID();
    public final UUID contractorManagerId = UUID.randomUUID();
    public final UUID contractorManager2Id = UUID.randomUUID();
    public final UUID networkManagerId = UUID.randomUUID();
    public final UUID workOrderId = UUID.randomUUID();
    public final UUID visitId = UUID.randomUUID();

    private final JdbcTemplate jdbc;

    public FulfillmentTestData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Общая очистка таблиц fulfillment + зависимых данных (без audit_log — append-only).
     *  Порядок учитывает FK, оставшиеся от тестов соседних контекстов (incident, equipment...). */
    public static void cleanup(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM attachment");
        jdbc.update("DELETE FROM part_consumption");
        jdbc.update("DELETE FROM acceptance");
        jdbc.update("DELETE FROM act");
        jdbc.update("DELETE FROM visit");
        jdbc.update("DELETE FROM wo_status_history");
        jdbc.update("DELETE FROM sla_timer");
        jdbc.update("DELETE FROM work_order");
        jdbc.update("DELETE FROM incident");
        jdbc.update("DELETE FROM sensor");
        jdbc.update("DELETE FROM equipment");
        jdbc.update("DELETE FROM pm_plan");
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM app_user_role");
        jdbc.update("DELETE FROM app_user");
        jdbc.update("DELETE FROM contract_zone");
        jdbc.update("DELETE FROM contract");
        jdbc.update("DELETE FROM store");
        jdbc.update("DELETE FROM contractor");
        jdbc.update("DELETE FROM network");
    }

    public void seed() {
        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)", networkId, "NET-1", "Сеть 1");

        insertStore(storeId, networkId, "S-1", "Магазин 1", "55.751000", "37.618000");
        insertStore(store2Id, networkId, "S-2", "Магазин 2", "59.938630", "30.314130");

        insertContractor(contractorId, "Подрядчик 1");
        insertContractor(contractor2Id, "Подрядчик 2");

        insertUser(technicianId, "tech1", Set.of(Role.TECHNICIAN), null, null, contractorId);
        insertUser(technician2Id, "tech2", Set.of(Role.TECHNICIAN), null, null, contractor2Id);
        insertUser(directorId, "director1", Set.of(Role.STORE_DIRECTOR), networkId, storeId, null);
        insertUser(director2Id, "director2", Set.of(Role.STORE_DIRECTOR), networkId, store2Id, null);
        insertUser(dispatcherId, "dispatcher1", Set.of(Role.DISPATCHER), networkId, null, null);
        insertUser(adminId, "admin1", Set.of(Role.ADMIN), null, null, null);
        insertUser(contractorManagerId, "cmanager1", Set.of(Role.CONTRACTOR_MANAGER), null, null, contractorId);
        insertUser(contractorManager2Id, "cmanager2", Set.of(Role.CONTRACTOR_MANAGER), null, null, contractor2Id);
        insertUser(networkManagerId, "nmanager1", Set.of(Role.NETWORK_MANAGER), networkId, null, null);

        insertWorkOrder(workOrderId, "IN_PROGRESS", technicianId, contractorId, storeId);
    }

    public void insertWorkOrder(UUID id, String status, UUID technicianId, UUID contractorId, UUID storeId) {
        jdbc.update("""
                INSERT INTO work_order (id, number, network_id, store_id, origin, title, priority,
                                        status, contractor_id, technician_id)
                VALUES (?, ?, ?, ?, 'INCIDENT', 'Тестовый наряд', 'MEDIUM', ?, ?, ?)
                """, id, "WO-" + id.toString().substring(0, 8), networkId, storeId, status,
                contractorId, technicianId);
    }

    public void insertVisit(UUID id, UUID workOrderId, UUID technicianId, String status) {
        jdbc.update("""
                INSERT INTO visit (id, work_order_id, technician_id, checkin_at, latitude, longitude,
                                   geofence_ok, status)
                VALUES (?, ?, ?, ?, 55.751000, 37.618000, true, ?)
                """, id, workOrderId, technicianId, Timestamp.from(NOW), status);
    }

    public void insertAct(UUID id, UUID workOrderId, String number, String status,
                          UUID contractorId, UUID storeId) {
        jdbc.update("""
                INSERT INTO act (id, work_order_id, number, amount, currency, status,
                                 network_id, contractor_id, store_id, created_at)
                VALUES (?, ?, ?, 0, 'RUB', ?, ?, ?, ?, ?)
                """, id, workOrderId, number, status, networkId, contractorId, storeId, Timestamp.from(NOW));
    }

    public int count(String table, UUID workOrderId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE work_order_id = ?", Integer.class, workOrderId);
        return count == null ? 0 : count;
    }

    public CurrentUser user(UUID userId, Role role, UUID storeId, UUID contractorId) {
        return new CurrentUser(userId, "user-" + userId.toString().substring(0, 8), "Тестовый пользователь",
                Set.of(role), role == Role.NETWORK_MANAGER ? networkId : null, storeId, contractorId);
    }

    public CurrentUser technician() {
        return user(technicianId, Role.TECHNICIAN, null, contractorId);
    }

    public CurrentUser technician2() {
        return user(technician2Id, Role.TECHNICIAN, null, contractor2Id);
    }

    public CurrentUser director() {
        return user(directorId, Role.STORE_DIRECTOR, storeId, null);
    }

    public CurrentUser director2() {
        return user(director2Id, Role.STORE_DIRECTOR, store2Id, null);
    }

    public CurrentUser dispatcher() {
        return user(dispatcherId, Role.DISPATCHER, null, null);
    }

    public CurrentUser admin() {
        return user(adminId, Role.ADMIN, null, null);
    }

    public CurrentUser contractorManager() {
        return user(contractorManagerId, Role.CONTRACTOR_MANAGER, null, contractorId);
    }

    public CurrentUser contractorManager2() {
        return user(contractorManager2Id, Role.CONTRACTOR_MANAGER, null, contractor2Id);
    }

    public CurrentUser networkManager() {
        return user(networkManagerId, Role.NETWORK_MANAGER, null, null);
    }

    public WorkOrderSnapshot snapshot(String status) {
        return snapshot(status, List.of());
    }

    public WorkOrderSnapshot snapshot(String status, List<Map<String, Object>> checklistTemplate) {
        return new WorkOrderSnapshot(workOrderId, "WO-T-0001", networkId, storeId, null, "INCIDENT",
                null, null, "Тестовый наряд", status, "MEDIUM", null, contractorId, technicianId,
                null, null, null, checklistTemplate, NOW);
    }

    public ru.storeops.core.directory.application.dto.StoreSnapshot storeSnapshot() {
        return new ru.storeops.core.directory.application.dto.StoreSnapshot(storeId, networkId,
                "S-1", "Магазин 1", "ACTIVE", new BigDecimal("55.751000"), new BigDecimal("37.618000"),
                "Europe/Moscow");
    }

    private void insertStore(UUID id, UUID networkId, String code, String name, String lat, String lon) {
        jdbc.update("""
                INSERT INTO store (id, network_id, code, name, latitude, longitude)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, networkId, code, name, new BigDecimal(lat), new BigDecimal(lon));
    }

    private void insertContractor(UUID id, String name) {
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?)", id, name);
    }

    private void insertUser(UUID id, String username, Set<Role> roles, UUID networkId,
                            UUID storeId, UUID contractorId) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, username, "test-hash", "Пользователь " + username, networkId, storeId, contractorId);
        for (Role role : roles) {
            jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role.name());
        }
    }
}
