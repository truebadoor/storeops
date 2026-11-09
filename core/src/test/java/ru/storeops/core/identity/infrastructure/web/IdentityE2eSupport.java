package ru.storeops.core.identity.infrastructure.web;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.flow.infrastructure.persistence.OutboxPoller;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.identity.application.AuditWriter;
import ru.storeops.core.identity.domain.AuditEntry;
import ru.storeops.core.identity.domain.AuditEntryRepository;
import ru.storeops.core.identity.domain.AuditSearchCriteria;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.identity.domain.UserRepository;
import ru.storeops.core.identity.infrastructure.security.BcryptPasswordHasher;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.SortOrder;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Общая база E2E-тестов identity: MockMvc, real-HTTP логин, управление тестовыми часами
 * (JwtTokenAdapter живёт по {@code ClockPort}, а NimbusJwtDecoder проверяет exp по
 * настенным часам — для детерминизма часы теста выравниваются по настенным в @BeforeAll).
 *
 * <p>audit_log append-only и не чистится — проверки аудита строятся на уникальных
 * entityId/action-фильтрах.
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=none")
abstract class IdentityE2eSupport extends AbstractIntegrationTest {

    protected static final String ADMIN_PASSWORD = "admin-password-1";
    private static final Instant CANONICAL_CLOCK = Instant.parse("2026-11-09T10:00:00Z");

    protected static Instant wallBase;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    BcryptPasswordHasher passwordHasher;

    @Autowired
    ru.storeops.core.identity.infrastructure.persistence.SpringDataUserRepository springDataUsers;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditEntryRepository auditEntryRepository;

    @Autowired
    JwtTokenAdapter tokenAdapter;

    @Autowired
    AuditWriter auditWriter;

    @Autowired
    OutboxRecordRepository outboxRecords;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    protected TransactionTemplate tx;

    @BeforeAll
    static void alignTestClockWithWallClock() {
        wallBase = Instant.now().minusSeconds(30);
        TestClockConfiguration.CLOCK.set(wallBase);
    }

    @AfterAll
    static void restoreCanonicalTestClock() {
        TestClockConfiguration.CLOCK.set(CANONICAL_CLOCK);
    }

    @BeforeEach
    void baseIdentitySetUp() {
        TestClockConfiguration.CLOCK.set(wallBase);
        tx = new TransactionTemplate(transactionManager);
        ru.storeops.core.identity.infrastructure.persistence.IdentityTestCleanup
                .cleanUsers(jdbcTemplate);
    }

    @AfterEach
    void restoreClockAfterTest() {
        TestClockConfiguration.CLOCK.set(wallBase);
    }

    protected ru.storeops.core.identity.infrastructure.persistence.SpringDataUserRepository users() {
        return springDataUsers;
    }

    protected String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    protected UUID newNetwork() {
        return ru.storeops.core.identity.infrastructure.persistence.IdentityTestCleanup.newNetwork(jdbcTemplate);
    }

    protected UUID newStore(UUID networkId) {
        return ru.storeops.core.identity.infrastructure.persistence.IdentityTestCleanup.newStore(jdbcTemplate, networkId);
    }

    protected UUID newContractor() {
        return ru.storeops.core.identity.infrastructure.persistence.IdentityTestCleanup.newContractor(jdbcTemplate);
    }

    protected String adminUsername() {
        return "admin-" + suffix();
    }

    protected String adminEmail() {
        return adminUsername() + "@storeops.test";
    }

    /** Создаёт пользователя напрямую через БД (мимо API). */
    protected User seedUser(String username, String password, Set<Role> roles,
                            UUID networkId, UUID storeId, UUID contractorId) {
        var user = User.register(UUID.randomUUID(), username, passwordHasher.encode(password),
                "Пользователь " + username, null, null, roles, networkId, storeId, contractorId,
                TestClockConfiguration.CLOCK.now());
        user.pullDomainEvents();
        return userRepository.save(user);
    }

    protected User seedAdmin() {
        return seedUser(adminUsername(), ADMIN_PASSWORD, Set.of(Role.ADMIN), null, null, null);
    }

    /** Настоящий HTTP-логин (POST /auth/login); падает, если статус не 200. */
    protected String loginAndGetToken(String username, String password) {
        var result = perform(post("/auth/login", Map.of("username", username, "password", password)));
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("Логин не удался: " + result.getResponse().getStatus());
        }
        return (String) parseBody(result).get("token");
    }

    protected String tokenOf(User user, String password) {
        return loginAndGetToken(user.username(), password);
    }

    protected MvcResult perform(MockHttpServletRequestBuilder request) {
        try {
            return mockMvc.perform(request).andReturn();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected MockHttpServletRequestBuilder post(String url, Object body) {
        try {
            return org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .post(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected MockHttpServletRequestBuilder patch(String url, Object body) {
        try {
            return org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .patch(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected MockHttpServletRequestBuilder get(String url, String bearerToken) {
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url);
        if (bearerToken != null) {
            request.header("Authorization", "Bearer " + bearerToken);
        }
        return request;
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> parseBody(MvcResult result) {
        try {
            return objectMapper.readValue(result.getResponse().getContentAsString(), Map.class);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Прогоняет outbox вручную: события → строки audit_log (в проде это OutboxScheduler).
     *  tick — внутри транзакции: markProcessed работает через dirty checking managed-сущностей. */
    protected void drainOutboxToAudit() {
        tx.executeWithoutResult(status ->
                new OutboxPoller(outboxRecords, List.of(auditWriter), TestClockConfiguration.CLOCK).tick());
    }

    protected List<AuditEntry> auditRows(String entityType, String entityId, String action, UUID networkId) {
        return auditEntryRepository
                .search(new AuditSearchCriteria(entityType, entityId, action, networkId, null, null),
                        PageRequest.of(0, 50, SortOrder.desc("id")).toPageable())
                .getContent();
    }
}
