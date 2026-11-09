package ru.storeops.core.ops.support;

import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeContractZoneLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeNetworkStoresLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeSlaPolicyLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeStoreLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeUserLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.RecordingSlaTimer;
import ru.storeops.core.ops.support.OpsTestDataSeeder.OpsTestData;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * База E2E-тестов ops: данные через JdbcTemplate (V1-таблицы), токены через
 * JwtTokenAdapter#issue, фейки портов соседних контекстов.
 */
@Import(OpsFakePortsConfig.class)
public abstract class OpsE2eBase extends AbstractIntegrationTest {

    @Autowired protected JdbcTemplate jdbc;
    @Autowired JwtTokenAdapter tokenAdapter;
    @Autowired protected OutboxRecordRepository outboxRepository;
    @Autowired protected FakeUserLookup users;
    @Autowired protected FakeSlaPolicyLookup policies;
    @Autowired protected FakeStoreLookup stores;
    @Autowired protected FakeContractZoneLookup contracts;
    @Autowired protected FakeNetworkStoresLookup networkStores;
    @Autowired protected RecordingSlaTimer slaTimer;

    protected OpsTestData d;

    protected void resetOpsWorld() {
        slaTimer.reset();
        contracts.reset();
        networkStores.reset();
        stores.reset();
        policies.clear();
        users.clear();
        outboxRepository.deleteAll();
        SecurityContextHolder.clearContext();
        d = OpsTestDataSeeder.seed(jdbc, users, policies, stores, contracts, networkStores);
        TestClockConfiguration.CLOCK.set(java.time.Instant.parse("2026-11-09T10:00:00Z"));
    }

    protected String token(UUID userId, String username, Set<Role> roles,
                           UUID networkId, UUID storeId, UUID contractorId) {
        return tokenAdapter.issue(new CurrentUser(userId, username, username, roles, networkId, storeId, contractorId));
    }

    protected String dispatcherToken() {
        return token(d.dispatcherId(), "disp-" + d.dispatcherId(), Set.of(Role.DISPATCHER), null, null, null);
    }

    protected String tech1Token() {
        return token(d.tech1Id(), "tech1-" + d.tech1Id(), Set.of(Role.TECHNICIAN), null, null, d.contractorXId());
    }

    protected String techOtherToken() {
        return token(d.techOtherId(), "tech2-" + d.techOtherId(), Set.of(Role.TECHNICIAN), null, null, d.contractorXId());
    }

    protected String techYToken() {
        return token(d.techYId(), "techy-" + d.techYId(), Set.of(Role.TECHNICIAN), null, null, d.contractorYId());
    }

    protected String director1Token() {
        return token(d.director1Id(), "dir1-" + d.director1Id(), Set.of(Role.STORE_DIRECTOR),
                d.networkId(), d.store1Id(), null);
    }

    protected String managerXToken() {
        return token(d.managerXId(), "mgrx-" + d.managerXId(), Set.of(Role.CONTRACTOR_MANAGER), null, null, d.contractorXId());
    }

    protected String managerYToken() {
        return token(d.managerYId(), "mgry-" + d.managerYId(), Set.of(Role.CONTRACTOR_MANAGER), null, null, d.contractorYId());
    }
}
