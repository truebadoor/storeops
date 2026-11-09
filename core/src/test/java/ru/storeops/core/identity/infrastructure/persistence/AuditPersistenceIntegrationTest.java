package ru.storeops.core.identity.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.storeops.core.flow.infrastructure.persistence.OutboxPoller;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.identity.application.AuditWriter;
import ru.storeops.core.identity.domain.AuditEntry;
import ru.storeops.core.identity.domain.AuditEntryRepository;
import ru.storeops.core.identity.domain.AuditSearchCriteria;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.SortOrder;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Журнал аудита: запись из доменных событий (в т.ч. через outbox-poller),
 * ручные login-записи (REQUIRES_NEW переживает откат), append-only триггер БД,
 * фильтры и пагинация поиска. audit_log не чистится — проверка по уникальным id.
 */
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=none")
class AuditPersistenceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    AuditEntryRepository auditEntries;

    @Autowired
    AuditWriter auditWriter;

    @Autowired
    EventPublisher eventPublisher;

    @Autowired
    OutboxRecordRepository outboxRecords;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    ClockPort clock;

    TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        outboxRecords.deleteAll();
    }

    @Test
    void handle_domainEvent_writesAuditRowWithActorFromPayload() {
        UUID workOrderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID networkId = UUID.randomUUID();
        var event = new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.assigned", Map.of(
                "actorUserId", actorId.toString(),
                "actorUsername", "dispatcher1",
                "networkId", networkId.toString(),
                "technicianId", actorId.toString()));

        auditWriter.handle(event);

        var rows = search(new AuditSearchCriteria("work_order", workOrderId.toString(), "wo.assigned",
                networkId, null, null));
        assertThat(rows).hasSize(1);
        var entry = rows.getFirst();
        assertThat(entry.entityType()).isEqualTo("work_order");
        assertThat(entry.entityId()).isEqualTo(workOrderId.toString());
        assertThat(entry.actorUserId()).isEqualTo(actorId);
        assertThat(entry.actorUsername()).isEqualTo("dispatcher1");
        assertThat(entry.payload()).containsEntry("technicianId", actorId.toString());
    }

    @Test
    void eventPublishedToOutbox_reachesAuditOnPollerTick() {
        UUID workOrderId = UUID.randomUUID();
        var event = new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.created", Map.of());

        tx.executeWithoutResult(status -> eventPublisher.publish(event));

        // до tick() записи аудита ещё нет
        assertThat(search(criteriaFor(workOrderId))).isEmpty();

        // tick обязан выполняться в транзакции: markProcessed срабатывает через dirty checking
        // managed-сущностей (у "голого" new OutboxPoller @Transactional-прокси нет)
        tx.executeWithoutResult(status ->
                new OutboxPoller(outboxRecords, List.of(auditWriter), TestClockConfiguration.CLOCK).tick());

        var rows = search(criteriaFor(workOrderId));
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().action()).isEqualTo("wo.created");
        assertThat(outboxRecords.findAll()).allSatisfy(r -> assertThat(r.status()).isEqualTo("PROCESSED"));
    }

    @Test
    void recordLogin_failure_survivesCallerTransactionRollback() {
        UUID userId = UUID.randomUUID();
        UUID networkId = UUID.randomUUID();

        tx.executeWithoutResult(status -> {
            auditWriter.recordLogin(userId, "rollback-user", networkId, false);
            status.setRollbackOnly();
        });

        var rows = search(new AuditSearchCriteria("auth", userId.toString(), "login_failure",
                networkId, null, null));
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().actorUsername()).isEqualTo("rollback-user");
        assertThat(rows.getFirst().payload()).containsEntry("outcome", "failure");
    }

    @Test
    void appendOnly_updateAuditRow_blockedByDatabaseTrigger() {
        auditWriter.handle(sampleEvent(UUID.randomUUID()));

        long id = search(allToday()).getFirst().id();

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE audit_log SET action = 'tampered' WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasRootCauseInstanceOf(java.sql.SQLException.class)
                .hasStackTraceContaining("append-only");
    }

    @Test
    void appendOnly_deleteAuditRow_blockedByDatabaseTrigger() {
        auditWriter.handle(sampleEvent(UUID.randomUUID()));

        long id = search(allToday()).getFirst().id();

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM audit_log WHERE id = ?", id))
                .isInstanceOf(DataAccessException.class)
                .hasStackTraceContaining("append-only");
    }

    @Test
    void search_filtersByEntityTypeEntityIdActionNetworkId() {
        UUID workOrderId = UUID.randomUUID();
        UUID incidentId = UUID.randomUUID();
        UUID network1 = UUID.randomUUID();
        UUID network2 = UUID.randomUUID();

        auditWriter.handle(new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.assigned", Map.of("networkId", network1.toString())));
        auditWriter.handle(new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.created", Map.of("networkId", network1.toString())));
        auditWriter.handle(new DomainEvent(UUID.randomUUID(), clock.now(), "incident", incidentId,
                "incident.created", Map.of("networkId", network2.toString())));

        assertThat(search(new AuditSearchCriteria("work_order", workOrderId.toString(), null, null, null, null)))
                .hasSize(2);
        assertThat(search(new AuditSearchCriteria("work_order", workOrderId.toString(), "wo.assigned",
                null, null, null))).hasSize(1);
        assertThat(search(new AuditSearchCriteria(null, incidentId.toString(), null, null, null, null)))
                .hasSize(1);
        assertThat(search(new AuditSearchCriteria("work_order", null, null, network1, null, null)))
                .hasSize(2);
        assertThat(search(new AuditSearchCriteria("work_order", null, null, network2, null, null)))
                .isEmpty();
        assertThat(search(new AuditSearchCriteria("work_order", workOrderId.toString(), "wo.assigned",
                network2, null, null))).isEmpty();
    }

    @Test
    void search_timeRangeFilters() {
        Instant t0 = clock.now();
        UUID entityId = UUID.randomUUID();
        String entityType = "test_range";
        writeAt(entityType, entityId, t0);
        writeAt(entityType, entityId, t0.plusSeconds(3600));
        writeAt(entityType, entityId, t0.plusSeconds(7200));

        assertThat(search(new AuditSearchCriteria(entityType, entityId.toString(), null, null,
                t0.plusSeconds(60), null))).hasSize(2);
        assertThat(search(new AuditSearchCriteria(entityType, entityId.toString(), null, null,
                null, t0.plusSeconds(5400)))).hasSize(2);
        assertThat(search(new AuditSearchCriteria(entityType, entityId.toString(), null, null,
                t0.plusSeconds(60), t0.plusSeconds(5400)))).hasSize(1);
        assertThat(search(new AuditSearchCriteria(entityType, entityId.toString(), null, null,
                t0.plusSeconds(9000), null))).isEmpty();
    }

    @Test
    void search_paginates_sortedByOccurredAtDesc() {
        Instant t0 = clock.now();
        UUID entityId = UUID.randomUUID();
        String entityType = "test_paging";
        writeAt(entityType, entityId, t0);
        writeAt(entityType, entityId, t0.plusSeconds(60));
        writeAt(entityType, entityId, t0.plusSeconds(120));

        var firstPage = auditEntries.search(
                new AuditSearchCriteria(entityType, entityId.toString(), null, null, null, null),
                PageRequest.of(0, 2, SortOrder.desc("occurredAt")).toPageable());

        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.getContent()).hasSize(2);
        assertThat(firstPage.getContent().getFirst().occurredAt()).isEqualTo(t0.plusSeconds(120));
        assertThat(firstPage.getContent().get(1).occurredAt()).isEqualTo(t0.plusSeconds(60));

        var secondPage = auditEntries.search(
                new AuditSearchCriteria(entityType, entityId.toString(), null, null, null, null),
                PageRequest.of(1, 2, SortOrder.desc("occurredAt")).toPageable());
        assertThat(secondPage.getContent()).hasSize(1);
        assertThat(secondPage.getContent().getFirst().occurredAt()).isEqualTo(t0);
    }

    // --- helpers ---------------------------------------------------------

    private DomainEvent sampleEvent(UUID aggregateId) {
        return new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", aggregateId,
                "wo.assigned", Map.of());
    }

    private void writeAt(String entityType, UUID entityId, Instant at) {
        auditEntries.save(AuditEntry.manual(at, "test.action", entityType, entityId.toString(),
                null, null, null, Map.of()));
    }

    private AuditSearchCriteria criteriaFor(UUID entityId) {
        return new AuditSearchCriteria("work_order", entityId.toString(), "wo.created", null, null, null);
    }

    /** «Сегодня» по фиксированным часам — только записи этого теста (entityType work_order, wo.assigned). */
    private AuditSearchCriteria allToday() {
        return new AuditSearchCriteria("work_order", null, "wo.assigned",
                null, clock.now().minusSeconds(60), clock.now().plusSeconds(60));
    }

    private List<AuditEntry> search(AuditSearchCriteria criteria) {
        return auditEntries.search(criteria, PageRequest.of(0, 50, SortOrder.desc("id")).toPageable()).getContent();
    }
}
