package ru.storeops.core.ops.support;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.ops.application.port.ContractZoneLookupPort;
import ru.storeops.core.ops.application.port.NetworkStoresLookupPort;
import ru.storeops.core.ops.application.port.VisitInterruptionPort;

/**
 * Фейки портов соседних контекстов для интеграционных/E2E тестов ops.
 * Провайдеры (identity/contracting/directory/flow) подставят реализации позже;
 * @Primary гарантирует приоритет фейков в этих тестах.
 */
@TestConfiguration(proxyBeanMethods = false)
public class OpsFakePortsConfig {

    @Bean
    @Primary
    FakeUserLookup fakeUserLookup() {
        return new FakeUserLookup();
    }

    @Bean
    @Primary
    FakeSlaPolicyLookup fakeSlaPolicyLookup() {
        return new FakeSlaPolicyLookup();
    }

    @Bean
    @Primary
    RecordingSlaTimer recordingSlaTimer() {
        return new RecordingSlaTimer();
    }

    @Bean
    @Primary
    FakeContractZoneLookup fakeContractZoneLookup() {
        return new FakeContractZoneLookup();
    }

    @Bean
    @Primary
    FakeNetworkStoresLookup fakeNetworkStoresLookup() {
        return new FakeNetworkStoresLookup();
    }

    @Bean
    @Primary
    FakeStoreLookup fakeStoreLookup() {
        return new FakeStoreLookup();
    }

    @Bean
    @Primary
    StubVisitInterruption stubVisitInterruption() {
        return new StubVisitInterruption();
    }

    // ============================ фейки ============================

    public static class FakeUserLookup implements UserLookupPort {
        private final Map<UUID, UserSnapshot> users = new HashMap<>();

        public void add(UserSnapshot user) {
            users.put(user.id(), user);
        }

        public void clear() {
            users.clear();
        }

        @Override
        public Optional<UserSnapshot> findById(UUID userId) {
            return Optional.ofNullable(users.get(userId));
        }

        @Override
        public Map<UUID, String> findNamesByIds(Collection<UUID> userIds) {
            if (userIds == null || userIds.isEmpty()) {
                return Map.of();
            }
            return users.entrySet().stream()
                    .filter(e -> userIds.contains(e.getKey()))
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> e.getValue().fullName()));
        }

        @Override
        public List<UserSnapshot> findActiveByRoleAndNetwork(String roleName, UUID networkId) {
            return List.of();
        }

        @Override
        public List<UserSnapshot> findActiveByRoleAndContractor(String roleName, UUID contractorId) {
            return List.of();
        }
    }

    public static class FakeSlaPolicyLookup implements SlaPolicyLookupPort {
        private final Map<String, SlaPolicySnapshot> byPriority = new HashMap<>();
        private final Map<UUID, SlaPolicySnapshot> byId = new HashMap<>();

        public void put(SlaPolicySnapshot policy) {
            byPriority.put(policy.priority(), policy);
            byId.put(policy.id(), policy);
        }

        public void clear() {
            byPriority.clear();
            byId.clear();
        }

        @Override
        public Optional<SlaPolicySnapshot> findById(UUID slaPolicyId) {
            return Optional.ofNullable(byId.get(slaPolicyId));
        }

        @Override
        public Optional<SlaPolicySnapshot> findByPriority(String priority) {
            return Optional.ofNullable(byPriority.get(priority));
        }
    }

    public static class RecordingSlaTimer implements SlaTimerPort {
        public record Call(UUID workOrderId, String action, String kind) {
        }

        public final List<Call> calls = new ArrayList<>();
        public final Map<UUID, List<SlaTimerSpec>> scheduled = new HashMap<>();

        public void reset() {
            calls.clear();
            scheduled.clear();
        }

        @Override
        public void schedule(UUID workOrderId, List<SlaTimerSpec> specs) {
            calls.add(new Call(workOrderId, "schedule", null));
            scheduled.put(workOrderId, new ArrayList<>(specs));
        }

        @Override
        public void cancelAll(UUID workOrderId) {
            calls.add(new Call(workOrderId, "cancelAll", null));
            scheduled.remove(workOrderId);
        }

        @Override
        public void markMet(UUID workOrderId, String kind) {
            calls.add(new Call(workOrderId, "markMet", kind));
        }

        public boolean markedMet(UUID workOrderId, String kind) {
            return calls.stream().anyMatch(c -> c.workOrderId().equals(workOrderId)
                    && "markMet".equals(c.action()) && kind.equals(c.kind()));
        }
    }

    public static class FakeContractZoneLookup implements ContractZoneLookupPort {
        private final Set<String> covered = new HashSet<>();

        public void cover(UUID contractorId, UUID storeId) {
            covered.add(contractorId + "|" + storeId);
        }

        public void reset() {
            covered.clear();
        }

        @Override
        public boolean contractCoversStore(UUID contractorId, UUID storeId) {
            return covered.contains(contractorId + "|" + storeId);
        }
    }

    public static class FakeNetworkStoresLookup implements NetworkStoresLookupPort {
        private final Map<UUID, List<UUID>> storesByNetwork = new HashMap<>();

        public void setStores(UUID networkId, List<UUID> storeIds) {
            storesByNetwork.put(networkId, storeIds);
        }

        public void reset() {
            storesByNetwork.clear();
        }

        @Override
        public List<UUID> findActiveStoreIds(UUID networkId) {
            return storesByNetwork.getOrDefault(networkId, List.of());
        }
    }

    public static class FakeStoreLookup implements StoreLookupPort {
        private final Map<UUID, StoreSnapshot> stores = new HashMap<>();

        public void add(StoreSnapshot store) {
            stores.put(store.id(), store);
        }

        public void reset() {
            stores.clear();
        }

        @Override
        public Optional<StoreSnapshot> findById(UUID storeId) {
            return Optional.ofNullable(stores.get(storeId));
        }
    }

    /** #285: ops-контексты без fulfillment поднимаются — прерывание визитов no-op. */
    public static class StubVisitInterruption implements VisitInterruptionPort {
        @Override
        public void interruptActiveVisits(UUID workOrderId) {
            // no-op: чек-ин/визиты — зона fulfillment, в ops-тестах их нет
        }
    }
}
