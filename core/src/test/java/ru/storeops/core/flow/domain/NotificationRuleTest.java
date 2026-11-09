package ru.storeops.core.flow.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.identity.application.port.UserLookupPort;

/**
 * Матрица правил уведомлений — на фейке UserLookupPort, без Spring.
 */
class NotificationRuleTest {

    private static final UUID WO = UUID.randomUUID();
    private static final UUID NETWORK = UUID.randomUUID();
    private static final UUID STORE = UUID.randomUUID();
    private static final UUID CONTRACTOR = UUID.randomUUID();
    private static final UUID TECH = UUID.randomUUID();
    private static final UUID MGR = UUID.randomUUID();
    private static final UUID DISPATCHER = UUID.randomUUID();
    private static final UUID OPS_HEAD = UUID.randomUUID();
    private static final UUID DIRECTOR_SAME_STORE = UUID.randomUUID();
    private static final UUID DIRECTOR_OTHER_STORE = UUID.randomUUID();

    private final FakeUserLookup users = new FakeUserLookup();
    private final NotificationRule rule = new NotificationRule(users);

    private WorkOrderRef ref() {
        return new WorkOrderRef(WO, "WO-2026-000001", NETWORK, STORE, CONTRACTOR, TECH, null);
    }

    private WorkOrderRef refWithKind(String kind) {
        return new WorkOrderRef(WO, "WO-2026-000001", NETWORK, STORE, CONTRACTOR, TECH, kind);
    }

    private List<String> recipients(List<NotificationPlan> plans) {
        return plans.stream().map(p -> p.recipientId().toString()).sorted().toList();
    }

    @Test
    void assigned_notifiesTechnicianAndContractorManagers() {
        var plans = rule.plansFor(NotificationRule.EVT_ASSIGNED, ref());

        assertThat(recipients(plans)).containsExactlyInAnyOrder(TECH.toString(), MGR.toString());
        assertThat(plans).allSatisfy(p -> {
            assertThat(p.eventType()).isEqualTo("wo.assigned");
            assertThat(p.entityType()).isEqualTo("work_order");
            assertThat(p.entityId()).isEqualTo(WO.toString());
            assertThat(p.title()).isNotBlank();
            assertThat(p.body()).contains("WO-2026-000001");
        });
    }

    @Test
    void assigned_inactiveTechnicianNotNotified() {
        users.replace(new UserSnapshot(TECH, "tech", "Техник", Set.of("TECHNICIAN"),
                null, null, CONTRACTOR, false));

        var plans = rule.plansFor(NotificationRule.EVT_ASSIGNED, ref());

        // техник неактивен → не уведомляется, менеджер подрядчика — уведомляется
        assertThat(recipients(plans)).containsExactly(MGR.toString());
    }

    @Test
    void assigned_unknownTechnicianSkipped() {
        var ref = new WorkOrderRef(WO, "WO-2026-000001", NETWORK, STORE, CONTRACTOR, UUID.randomUUID(), null);

        assertThat(rule.plansFor(NotificationRule.EVT_ASSIGNED, ref))
                .extracting(NotificationPlan::recipientId)
                .containsExactly(MGR);
    }

    @Test
    void assigned_withoutContractorOnlyTechnician() {
        var ref = new WorkOrderRef(WO, "WO-2026-000001", NETWORK, STORE, null, TECH, null);

        var plans = rule.plansFor(NotificationRule.EVT_ASSIGNED, ref);

        assertThat(recipients(plans)).containsExactly(TECH.toString());
    }

    @Test
    void slaBreached_notifiesNetworkDispatchersAndAllOperationsHeads() {
        var plans = rule.plansFor(NotificationRule.EVT_SLA_BREACHED, refWithKind("REACTION"));

        assertThat(recipients(plans)).containsExactlyInAnyOrder(DISPATCHER.toString(), OPS_HEAD.toString());
        assertThat(plans.getFirst().body()).contains("реакция");
        // SLA-факт дедуплицируется по наряду + типу таймера
        assertThat(plans.getFirst().entityId()).isEqualTo(WO + ".REACTION");
    }

    @Test
    void slaBreached_differentTimerKindsAreDistinctFacts() {
        var reaction = rule.plansFor(NotificationRule.EVT_SLA_BREACHED, refWithKind("REACTION"));
        var resolution = rule.plansFor(NotificationRule.EVT_SLA_BREACHED, refWithKind("RESOLUTION"));

        assertThat(reaction.getFirst().entityId()).isNotEqualTo(resolution.getFirst().entityId());
        assertThat(reaction.getFirst().entityId()).isEqualTo(WO + ".REACTION");
        assertThat(resolution.getFirst().entityId()).isEqualTo(WO + ".RESOLUTION");
    }

    @Test
    void rejected_notifiesContractorManagersAndDispatchers() {
        var plans = rule.plansFor(NotificationRule.EVT_REJECTED, ref());

        assertThat(recipients(plans)).containsExactlyInAnyOrder(MGR.toString(), DISPATCHER.toString());
    }

    @Test
    void accepted_notifiesOnlyTechnician() {
        var plans = rule.plansFor(NotificationRule.EVT_ACCEPTED, ref());

        assertThat(recipients(plans)).containsExactly(TECH.toString());
    }

    @Test
    void closed_notifiesOnlyStoreDirectorOfTheSameStore() {
        var plans = rule.plansFor(NotificationRule.EVT_CLOSED, ref());

        assertThat(recipients(plans)).containsExactly(DIRECTOR_SAME_STORE.toString());
    }

    @Test
    void closed_withoutStoreNoRecipients() {
        var ref = new WorkOrderRef(WO, "WO-2026-000001", NETWORK, null, CONTRACTOR, TECH, null);

        assertThat(rule.plansFor(NotificationRule.EVT_CLOSED, ref)).isEmpty();
    }

    @Test
    void unknownEventTypeOrBrokenRefNoPlans() {
        assertThat(rule.plansFor("wo.en_route", ref())).isEmpty();
        assertThat(rule.plansFor(null, ref())).isEmpty();
        assertThat(rule.plansFor(NotificationRule.EVT_ASSIGNED, null)).isEmpty();
    }

    @Test
    void duplicateRecipientAppearsOnce() {
        // один пользователь — и техник, и менеджер подрядчика: в списке не дублируется
        users.replace(new UserSnapshot(TECH, "both", "Техник-менеджер",
                Set.of("TECHNICIAN", "CONTRACTOR_MANAGER"), null, null, CONTRACTOR, true));

        var plans = rule.plansFor(NotificationRule.EVT_ASSIGNED, ref());

        assertThat(plans).extracting(NotificationPlan::recipientId)
                .containsExactlyInAnyOrder(TECH, MGR);
    }

    // ============================ фейк UserLookupPort ============================

    /** Фейк с семантикой реального порта: активен + роль + скоуп. */
    static class FakeUserLookup implements UserLookupPort {

        private final List<UserSnapshot> all = new ArrayList<>();

        FakeUserLookup() {
            add(new UserSnapshot(TECH, "tech", "Техник", Set.of("TECHNICIAN"),
                    null, null, CONTRACTOR, true));
            add(new UserSnapshot(MGR, "mgr", "Менеджер", Set.of("CONTRACTOR_MANAGER"),
                    null, null, CONTRACTOR, true));
            add(new UserSnapshot(DISPATCHER, "disp", "Диспетчер", Set.of("DISPATCHER"),
                    NETWORK, null, null, true));
            add(new UserSnapshot(OPS_HEAD, "ops", "Рук. эксплуатации", Set.of("OPERATIONS_HEAD"),
                    null, null, null, true));
            add(new UserSnapshot(DIRECTOR_SAME_STORE, "dir1", "Директор 1",
                    Set.of("STORE_DIRECTOR"), NETWORK, STORE, null, true));
            add(new UserSnapshot(DIRECTOR_OTHER_STORE, "dir2", "Директор 2",
                    Set.of("STORE_DIRECTOR"), NETWORK, UUID.randomUUID(), null, true));
        }

        void replace(UserSnapshot user) {
            all.removeIf(u -> u.id().equals(user.id()));
            add(user);
        }

        private void add(UserSnapshot user) {
            all.add(user);
        }

        @Override
        public Optional<UserSnapshot> findById(UUID userId) {
            return all.stream().filter(u -> u.id().equals(userId)).findFirst();
        }

        @Override
        public List<UserSnapshot> findActiveByRoleAndNetwork(String roleName, UUID networkId) {
            return all.stream()
                    .filter(u -> u.isActive() && u.roles().contains(roleName))
                    .filter(u -> networkId == null || networkId.equals(u.networkId()))
                    .toList();
        }

        @Override
        public List<UserSnapshot> findActiveByRoleAndContractor(String roleName, UUID contractorId) {
            if (contractorId == null) {
                return List.of();
            }
            return all.stream()
                    .filter(u -> u.isActive() && u.roles().contains(roleName))
                    .filter(u -> contractorId.equals(u.contractorId()))
                    .toList();
        }
    }
}
