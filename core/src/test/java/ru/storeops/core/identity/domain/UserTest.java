package ru.storeops.core.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.Role;

/**
 * Инварианты агрегата User (чистый JUnit, без Spring):
 * ≥1 роль; CONTRACTOR_MANAGER/TECHNICIAN → contractorId; STORE_DIRECTOR → storeId;
 * NETWORK_MANAGER → networkId; нарушение → DomainRuleViolationException (409).
 */
class UserTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private static final UUID NETWORK_ID = UUID.fromString("aaaaaaa1-0000-0000-0000-000000000001");
    private static final UUID STORE_ID = UUID.fromString("aaaaaaa2-0000-0000-0000-000000000002");
    private static final UUID CONTRACTOR_ID = UUID.fromString("aaaaaaa3-0000-0000-0000-000000000003");

    @Test
    void register_withDispatcherRole_createsActiveUserAndRegistersCreatedEvent() {
        var user = User.register(UUID.randomUUID(), "dispatcher1", "{bcrypt}hash",
                "Диспетчер Первый", "d1@storeops.ru", "+7 900 000-00-01",
                Set.of(Role.DISPATCHER), NETWORK_ID, null, null, NOW);

        assertThat(user.username()).isEqualTo("dispatcher1");
        assertThat(user.isActive()).isTrue();
        assertThat(user.roles()).containsExactly(Role.DISPATCHER);
        assertThat(user.email()).isEqualTo("d1@storeops.ru");
        assertThat(user.createdAt()).isEqualTo(NOW);
        assertThat(user.updatedAt()).isEqualTo(NOW);

        var events = user.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("user.created");
        assertThat(events.getFirst().aggregateType()).isEqualTo("user");
        assertThat(events.getFirst().payload()).containsEntry("username", "dispatcher1");
    }

    @Test
    void register_withoutRoles_violatesDomainRule() {
        assertThatThrownBy(() -> User.register(UUID.randomUUID(), "noroles", "{bcrypt}hash",
                "Без Ролей", null, null, Set.of(), null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("минимум одна роль");
    }

    @Test
    void register_contractorManagerWithoutContractorId_violatesDomainRule() {
        assertThatThrownBy(() -> User.register(UUID.randomUUID(), "cm1", "{bcrypt}hash",
                "Менеджер Подрядчика", null, null, Set.of(Role.CONTRACTOR_MANAGER),
                null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("contractorId");
    }

    @Test
    void register_technicianWithoutContractorId_violatesDomainRule() {
        assertThatThrownBy(() -> User.register(UUID.randomUUID(), "tech1", "{bcrypt}hash",
                "Техник", null, null, Set.of(Role.TECHNICIAN), null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("contractorId");
    }

    @Test
    void register_storeDirectorWithoutStoreId_violatesDomainRule() {
        assertThatThrownBy(() -> User.register(UUID.randomUUID(), "sd1", "{bcrypt}hash",
                "Директор", null, null, Set.of(Role.STORE_DIRECTOR), NETWORK_ID, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("storeId");
    }

    @Test
    void register_networkManagerWithoutNetworkId_violatesDomainRule() {
        assertThatThrownBy(() -> User.register(UUID.randomUUID(), "nm1", "{bcrypt}hash",
                "Менеджер Сети", null, null, Set.of(Role.NETWORK_MANAGER), null, STORE_ID, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("networkId");
    }

    @Test
    void register_contractorStaffWithContractorId_passesInvariant() {
        var user = User.register(UUID.randomUUID(), "tech2", "{bcrypt}hash", "Техник Второй",
                null, null, Set.of(Role.TECHNICIAN, Role.CONTRACTOR_MANAGER),
                null, null, CONTRACTOR_ID, NOW);

        assertThat(user.contractorId()).isEqualTo(CONTRACTOR_ID);
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void assignRoles_replacesRolesAndRegistersUpdatedEvent() {
        var user = User.register(UUID.randomUUID(), "mgr1", "{bcrypt}hash", "Менеджер",
                null, null, Set.of(Role.DISPATCHER), null, null, null, NOW);
        user.pullDomainEvents();

        user.assignRoles(Set.of(Role.OPERATIONS_HEAD, Role.DISPATCHER), NOW.plusSeconds(10));

        assertThat(user.roles()).containsExactlyInAnyOrder(Role.OPERATIONS_HEAD, Role.DISPATCHER);
        assertThat(user.updatedAt()).isEqualTo(NOW.plusSeconds(10));
        var events = user.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("user.updated");
    }

    @Test
    void assignRoles_emptyRoles_violatesDomainRule() {
        var user = aDispatcher();

        assertThatThrownBy(() -> user.assignRoles(Set.of(), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("минимум одна роль");
    }

    @Test
    void changeScope_nullArgs_keepScope_valuesUnchanged() {
        var user = User.register(UUID.randomUUID(), "tech3", "{bcrypt}hash", "Техник Третий",
                null, null, Set.of(Role.TECHNICIAN), null, null, CONTRACTOR_ID, NOW);
        user.pullDomainEvents();

        user.changeScope(null, null, null, NOW);

        assertThat(user.contractorId()).isEqualTo(CONTRACTOR_ID); // null = не менять
        assertThat(user.pullDomainEvents()).isEmpty(); // изменений нет — события не регистрируются
    }

    @Test
    void assignRoles_switchingToTechnician_withoutContractorId_violatesDomainRule() {
        var user = aDispatcher();

        assertThatThrownBy(() -> user.assignRoles(Set.of(Role.TECHNICIAN), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("contractorId");
    }

    @Test
    void changePassword_updatesHash() {
        var user = aDispatcher();

        user.changePassword("{bcrypt}new-hash", NOW.plusSeconds(5));

        assertThat(user.passwordHash()).isEqualTo("{bcrypt}new-hash");
        assertThat(user.updatedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void changePassword_blankHash_violatesDomainRule() {
        var user = aDispatcher();

        assertThatThrownBy(() -> user.changePassword(" ", NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Хеш пароля обязателен");
    }

    @Test
    void updateProfile_changesContacts_nullKeepsValues() {
        var user = aDispatcher();
        user.pullDomainEvents();

        user.updateProfile("Диспетчер Переименованный", "new@storeops.ru", null, NOW);

        assertThat(user.fullName()).isEqualTo("Диспетчер Переименованный");
        assertThat(user.email()).isEqualTo("new@storeops.ru");
        assertThat(user.phone()).isEqualTo("+7 900 000-00-01"); // null = не менять
        assertThat(user.pullDomainEvents()).hasSize(1);
    }

    @Test
    void deactivate_thenActivate_togglesVisibilityFlag() {
        var user = aDispatcher();
        user.pullDomainEvents();

        user.deactivate(NOW);
        assertThat(user.isActive()).isFalse();
        user.deactivate(NOW); // повторно — без нового события
        assertThat(user.pullDomainEvents()).hasSize(1);

        user.activate(NOW.plusSeconds(1));
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void toCurrentUser_carriesIdentityAndScope() {
        var user = User.register(UUID.randomUUID(), "nm2", "{bcrypt}hash", "Менеджер Сети Второй",
                null, null, Set.of(Role.NETWORK_MANAGER), NETWORK_ID, null, null, NOW);
        user.pullDomainEvents();

        CurrentUser principal = user.toCurrentUser();

        assertThat(principal.userId()).isEqualTo(user.id());
        assertThat(principal.username()).isEqualTo("nm2");
        assertThat(principal.roles()).containsExactly(Role.NETWORK_MANAGER);
        assertThat(principal.networkId()).isEqualTo(NETWORK_ID);
        assertThat(principal.isInternal()).isTrue();
    }

    @Test
    void reconstitute_fromDatabase_hasNoPendingEvents() {
        var id = UUID.randomUUID();
        var user = User.reconstitute(id, "sd2", "{bcrypt}hash", "Директор Второй",
                null, null, Set.of(Role.STORE_DIRECTOR), NETWORK_ID, STORE_ID, null,
                false, NOW, NOW);

        assertThat(user.id()).isEqualTo(id);
        assertThat(user.isActive()).isFalse();
        assertThat(user.pullDomainEvents()).isEmpty();
    }

    @Test
    void updatedEvent_payloadCarriesRolesAndActivity() {
        var user = aDispatcher();
        user.pullDomainEvents();

        user.deactivate(NOW);

        DomainEvent event = user.pullDomainEvents().getFirst();
        assertThat(event.type()).isEqualTo("user.updated");
        assertThat(event.payload()).containsEntry("isActive", false);
        assertThat((Iterable<String>) event.payload().get("roles")).contains("DISPATCHER");
    }

    private static User aDispatcher() {
        return User.register(UUID.randomUUID(), "dispatcherX", "{bcrypt}hash", "Диспетчер Икс",
                "dx@storeops.ru", "+7 900 000-00-01", Set.of(Role.DISPATCHER),
                NETWORK_ID, null, null, NOW);
    }
}
