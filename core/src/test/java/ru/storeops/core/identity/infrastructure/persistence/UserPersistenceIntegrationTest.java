package ru.storeops.core.identity.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.identity.domain.UserRepository;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;

/**
 * Адаптеры persistence: roundtrip агрегата, уникальности username/email,
 * семантика UserLookupPort (role+network, role+contractor, только isActive).
 *
 * <p>ddl-auto=none: строгая validate-проверка ВСЕХ entity-модулей модуля ломается
 * при transient-состояниях чужих контекстов; корректность маппинга identity
 * проверяется реальными SQL-запросами этих тестов.
 */
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=none")
class UserPersistenceIntegrationTest extends AbstractIntegrationTest {

    private static final UUID NETWORK_1 = UUID.fromString("bbbbbbb1-0000-0000-0000-000000000001");
    private static final UUID NETWORK_2 = UUID.fromString("bbbbbbb2-0000-0000-0000-000000000002");
    private static final UUID CONTRACTOR_1 = UUID.fromString("bbbbbbb3-0000-0000-0000-000000000003");
    private static final UUID CONTRACTOR_2 = UUID.fromString("bbbbbbb4-0000-0000-0000-000000000004");

    @Autowired
    SpringDataUserRepository springDataUsers;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserLookupPort userLookupPort;

    @Autowired
    ClockPort clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clean() {
        IdentityTestCleanup.cleanUsers(jdbcTemplate);
        // справочники под фиксированные скоуп-константы теста (FK app_user→network/contractor)
        IdentityTestCleanup.seedNetwork(jdbcTemplate, NETWORK_1);
        IdentityTestCleanup.seedNetwork(jdbcTemplate, NETWORK_2);
        IdentityTestCleanup.seedContractor(jdbcTemplate, CONTRACTOR_1);
        IdentityTestCleanup.seedContractor(jdbcTemplate, CONTRACTOR_2);
    }

    @Test
    void saveAndLoad_roundTripsRolesAndScope() {
        Instant now = clock.now();
        var user = User.register(UUID.randomUUID(), "roundtrip-admin", "{bcrypt}hash-x",
                "  Администратор Раундтрип  ", "  rt@storeops.ru  ", "+7 900 111-22-33",
                Set.of(Role.ADMIN, Role.DISPATCHER), NETWORK_1, null, null, now);
        user.pullDomainEvents();

        userRepository.save(user);
        var loaded = userRepository.findById(user.id()).orElseThrow();

        assertThat(loaded.username()).isEqualTo("roundtrip-admin");
        assertThat(loaded.fullName()).isEqualTo("  Администратор Раундтрип  "); // ФИО хранится как введено
        assertThat(loaded.email()).isEqualTo("rt@storeops.ru"); // email/phone тримятся
        assertThat(loaded.roles()).containsExactlyInAnyOrder(Role.ADMIN, Role.DISPATCHER);
        assertThat(loaded.networkId()).isEqualTo(NETWORK_1);
        assertThat(loaded.isActive()).isTrue();
        assertThat(loaded.createdAt()).isEqualTo(now);
        assertThat(loaded.pullDomainEvents()).isEmpty(); // восстановление без событий
    }

    @Test
    void findByUsername_isCaseSensitive() {
        savedUser("AdminCase", Set.of(Role.ADMIN), null, null, null, true);

        assertThat(userRepository.findByUsername("AdminCase")).isPresent();
        assertThat(userRepository.findByUsername("admincase")).isEmpty();
    }

    @Test
    void usernameUniqueness_detectedAndIgnoredForSameIdOnPatch() {
        var user = savedUser("unique-admin", Set.of(Role.ADMIN), null, null, null, true);

        assertThat(userRepository.existsByUsername("unique-admin", null)).isTrue();
        assertThat(userRepository.existsByUsername("unique-admin", user.id())).isFalse();
        assertThat(userRepository.existsByUsername("unique-admin", UUID.randomUUID())).isTrue();
        assertThat(userRepository.existsByUsername("unique-admin-2", null)).isFalse();
    }

    @Test
    void emailUniqueness_isCaseInsensitive() {
        var user = User.register(UUID.randomUUID(), "email-owner", "{bcrypt}h", "Владелец Почты",
                "Ops@Storeops.ru", null, Set.of(Role.OPERATIONS_HEAD), null, null, null, clock.now());
        userRepository.save(user);

        assertThat(userRepository.existsByEmail("ops@storeops.ru", null)).isTrue();
        assertThat(userRepository.existsByEmail("OPS@STOREOPS.RU", user.id())).isFalse();
        assertThat(userRepository.existsByEmail(null, null)).isFalse();
    }

    @Test
    void lookup_byRoleAndNetwork_returnsOnlyActiveMatchingUsers() {
        savedUser("d-n1", Set.of(Role.DISPATCHER), NETWORK_1, null, null, true);
        savedUser("d-n2", Set.of(Role.DISPATCHER), NETWORK_2, null, null, true);
        savedUser("d-n1-off", Set.of(Role.DISPATCHER), NETWORK_1, null, null, false);
        savedUser("nm-n1", Set.of(Role.NETWORK_MANAGER), NETWORK_1, null, null, true);

        var found = userLookupPort.findActiveByRoleAndNetwork("DISPATCHER", NETWORK_1);

        assertThat(found).hasSize(1);
        assertThat(found.getFirst().username()).isEqualTo("d-n1");
        assertThat(found.getFirst().isActive()).isTrue();
        assertThat(found.getFirst().roles()).containsExactly("DISPATCHER");
    }

    @Test
    void lookup_byRoleAndNetwork_nullNetwork_returnsAllActiveWithRole() {
        savedUser("d-n1", Set.of(Role.DISPATCHER), NETWORK_1, null, null, true);
        savedUser("d-n2", Set.of(Role.DISPATCHER), NETWORK_2, null, null, true);
        savedUser("d-off", Set.of(Role.DISPATCHER), null, null, null, false);

        var found = userLookupPort.findActiveByRoleAndNetwork("dispatcher", null);

        // в общей БД есть и чужие диспетчеры (ops) — проверяем своих и исключение неактивных
        assertThat(found).extracting(r -> r.username())
                .contains("d-n1", "d-n2")
                .doesNotContain("d-off");
    }

    @Test
    void lookup_byRoleAndContractor_returnsOnlyActiveContractorStaff() {
        savedUser("tech-c1", Set.of(Role.TECHNICIAN), null, null, CONTRACTOR_1, true);
        savedUser("tech-c1-off", Set.of(Role.TECHNICIAN), null, null, CONTRACTOR_1, false);
        savedUser("tech-c2", Set.of(Role.TECHNICIAN), null, null, CONTRACTOR_2, true);
        savedUser("mgr-c1", Set.of(Role.CONTRACTOR_MANAGER), null, null, CONTRACTOR_1, true);

        var technicians = userLookupPort.findActiveByRoleAndContractor("TECHNICIAN", CONTRACTOR_1);

        assertThat(technicians).hasSize(1);
        assertThat(technicians.getFirst().username()).isEqualTo("tech-c1");
        assertThat(technicians.getFirst().contractorId()).isEqualTo(CONTRACTOR_1);

        var managers = userLookupPort.findActiveByRoleAndContractor("CONTRACTOR_MANAGER", CONTRACTOR_1);
        assertThat(managers).extracting(r -> r.username()).containsExactly("mgr-c1");
    }

    @Test
    void lookup_unknownRole_returnsEmptyList() {
        assertThat(userLookupPort.findActiveByRoleAndNetwork("SUPERHERO", null)).isEmpty();
        assertThat(userLookupPort.findActiveByRoleAndContractor("SUPERHERO", CONTRACTOR_1)).isEmpty();
    }

    @Test
    void lookup_findById_includesInactiveUsers() {
        var user = savedUser("off-tech", Set.of(Role.TECHNICIAN), null, null, CONTRACTOR_1, false);

        var snapshot = userLookupPort.findById(user.id()).orElseThrow();

        assertThat(snapshot.isActive()).isFalse();
        assertThat(snapshot.contractorId()).isEqualTo(CONTRACTOR_1);
        assertThat(userLookupPort.findById(UUID.randomUUID())).isEmpty();
    }

    private User savedUser(String username, Set<Role> roles, UUID networkId, UUID storeId,
                           UUID contractorId, boolean active) {
        var user = User.register(UUID.randomUUID(), username, "{bcrypt}hash", "Пользователь " + username,
                username + "@storeops.test", null, roles, networkId, storeId, contractorId, clock.now());
        user.pullDomainEvents();
        var saved = userRepository.save(user);
        if (!active) {
            saved.deactivate(clock.now());
            saved.pullDomainEvents();
            saved = userRepository.save(saved);
        }
        return saved;
    }
}
