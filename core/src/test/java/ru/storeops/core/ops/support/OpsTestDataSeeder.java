package ru.storeops.core.ops.support;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeContractZoneLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeNetworkStoresLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeSlaPolicyLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeStoreLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeUserLookup;
import ru.storeops.core.shared.domain.Role;

/**
 * Минимальные данные сети/магазинов/SLA-политики/подрядчиков/пользователей
 * (INSERT через JdbcTemplate; таблицы directory/contracting/identity уже в V1)
 * + начинка фейков портов соседних контекстов.
 */
public final class OpsTestDataSeeder {

    /** SLA-политика MEDIUM: реакция 60 мин, прибытие 120 мин, устранение 480 мин. */
    public static final long REACTION_MIN = 60;
    public static final long ARRIVAL_MIN = 120;
    public static final long RESOLUTION_MIN = 480;

    public record OpsTestData(
            UUID networkId, UUID zoneId, UUID store1Id, UUID store2Id,
            UUID slaPolicyId, UUID contractorXId, UUID contractorYId,
            UUID dispatcherId, UUID tech1Id, UUID techOtherId, UUID techYId,
            UUID director1Id, UUID director2Id, UUID managerXId, UUID managerYId) {
    }

    private OpsTestDataSeeder() {
    }

    public static OpsTestData seed(JdbcTemplate jdbc, FakeUserLookup users, FakeSlaPolicyLookup policies,
                                   FakeStoreLookup stores, FakeContractZoneLookup contracts,
                                   FakeNetworkStoresLookup networkStores) {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        UUID networkId = UUID.randomUUID();
        UUID zoneId = UUID.randomUUID();
        UUID store1Id = UUID.randomUUID();
        UUID store2Id = UUID.randomUUID();
        UUID slaPolicyId = UUID.randomUUID();
        UUID contractorXId = UUID.randomUUID();
        UUID contractorYId = UUID.randomUUID();
        UUID dispatcherId = UUID.randomUUID();
        UUID tech1Id = UUID.randomUUID();
        UUID techOtherId = UUID.randomUUID();
        UUID techYId = UUID.randomUUID();
        UUID director1Id = UUID.randomUUID();
        UUID director2Id = UUID.randomUUID();
        UUID managerXId = UUID.randomUUID();
        UUID managerYId = UUID.randomUUID();

        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)",
                networkId, "net-" + uid, "Сеть " + uid);
        jdbc.update("INSERT INTO service_zone (id, name) VALUES (?, ?)", zoneId, "Зона " + uid);
        jdbc.update("INSERT INTO store (id, network_id, service_zone_id, code, name, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                store1Id, networkId, zoneId, "s1-" + uid, "Магазин 1 " + uid);
        jdbc.update("INSERT INTO store (id, network_id, service_zone_id, code, name, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                store2Id, networkId, zoneId, "s2-" + uid, "Магазин 2 " + uid);
        jdbc.update("""
                INSERT INTO sla_policy (id, code, name, priority, reaction_minutes, arrival_minutes, resolution_minutes)
                VALUES (?, ?, ?, 'MEDIUM', ?, ?, ?)
                """, slaPolicyId, "sla-" + uid, "SLA MEDIUM " + uid, REACTION_MIN, ARRIVAL_MIN, RESOLUTION_MIN);
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?)", contractorXId, "Подрядчик X " + uid);
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?)", contractorYId, "Подрядчик Y " + uid);

        insertUser(jdbc, users, dispatcherId, "disp-" + uid, "Диспетчер", null, null, null, Role.DISPATCHER);
        insertUser(jdbc, users, tech1Id, "tech1-" + uid, "Техник Один", null, null, contractorXId, Role.TECHNICIAN);
        insertUser(jdbc, users, techOtherId, "tech2-" + uid, "Техник Другой", null, null, contractorXId, Role.TECHNICIAN);
        insertUser(jdbc, users, techYId, "techy-" + uid, "Техник Y", null, null, contractorYId, Role.TECHNICIAN);
        insertUser(jdbc, users, director1Id, "dir1-" + uid, "Директор 1", networkId, store1Id, null, Role.STORE_DIRECTOR);
        insertUser(jdbc, users, director2Id, "dir2-" + uid, "Директор 2", networkId, store2Id, null, Role.STORE_DIRECTOR);
        insertUser(jdbc, users, managerXId, "mgrx-" + uid, "Менеджер X", null, null, contractorXId, Role.CONTRACTOR_MANAGER);
        insertUser(jdbc, users, managerYId, "mgry-" + uid, "Менеджер Y", null, null, contractorYId, Role.CONTRACTOR_MANAGER);

        policies.put(new SlaPolicySnapshot(slaPolicyId, "sla-" + uid, "SLA MEDIUM " + uid,
                "MEDIUM", REACTION_MIN, ARRIVAL_MIN, RESOLUTION_MIN));

        stores.add(new StoreSnapshot(store1Id, networkId, "s1-" + uid, "Магазин 1 " + uid, "ACTIVE", null, null, "Europe/Moscow"));
        stores.add(new StoreSnapshot(store2Id, networkId, "s2-" + uid, "Магазин 2 " + uid, "ACTIVE", null, null, "Europe/Moscow"));

        // контрактная зона: X покрывает оба магазина сети; Y — не покрыт (для негативных кейсов)
        contracts.cover(contractorXId, store1Id);
        contracts.cover(contractorXId, store2Id);
        networkStores.setStores(networkId, List.of(store1Id, store2Id));

        return new OpsTestData(networkId, zoneId, store1Id, store2Id, slaPolicyId,
                contractorXId, contractorYId, dispatcherId, tech1Id, techOtherId, techYId,
                director1Id, director2Id, managerXId, managerYId);
    }

    private static void insertUser(JdbcTemplate jdbc, FakeUserLookup users, UUID id, String username,
                                   String fullName, UUID networkId, UUID storeId, UUID contractorId,
                                   Role role) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'test-hash', ?, ?, ?, ?, true)
                """, id, username, fullName, networkId, storeId, contractorId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role.name());
        users.add(new UserSnapshot(id, username, fullName, setOf(role), networkId, storeId, contractorId, true));
    }

    private static java.util.Set<String> setOf(Role role) {
        return java.util.Set.of(role.name());
    }
}
