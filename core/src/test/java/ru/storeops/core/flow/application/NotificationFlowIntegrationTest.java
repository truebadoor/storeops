package ru.storeops.core.flow.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.storeops.core.flow.infrastructure.persistence.OutboxPoller;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.flow.support.FlowTestDataSeeder;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Поток уведомлений: событие в outbox → SlaNotificationHandler → строки notification.
 * Дедупликация (recipient, event_type, entity_id) — повтор не создаёт дубль;
 * SLA-события разных таймеров — разные факты; отсутствующий наряд не блокирует.
 */
class NotificationFlowIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    EventPublisher eventPublisher;

    @Autowired
    OutboxRecordRepository outboxRepository;

    @Autowired
    SlaNotificationHandler handler;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    TransactionTemplate tx;
    OutboxPoller outboxPoller;
    FlowTestDataSeeder.FlowData data;

    private static final java.time.Instant BASE = java.time.Instant.parse("2026-11-09T10:00:00Z");

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        outboxPoller = new OutboxPoller(outboxRepository, java.util.List.of(handler),
                TestClockConfiguration.CLOCK);
        data = FlowTestDataSeeder.seed(jdbc);
        jdbc.update("DELETE FROM notification");
        outboxRepository.deleteAll();
        ((ru.storeops.core.testsupport.FixedClock) ru.storeops.core.testsupport.TestClockConfiguration.CLOCK).set(BASE);
    }

    private Map<String, Object> payload(String status) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("woId", data.workOrderId().toString());
        payload.put("number", "WO-FLOW-" + data.usernamePrefix());
        payload.put("origin", "INCIDENT");
        payload.put("storeId", data.storeId().toString());
        payload.put("networkId", data.networkId().toString());
        payload.put("status", status);
        payload.put("contractorId", data.contractorId().toString());
        payload.put("technicianId", data.techId().toString());
        return payload;
    }

    private void publish(String eventType, Map<String, Object> payload) {
        tx.executeWithoutResult(s -> eventPublisher.publish(new DomainEvent(
                UUID.randomUUID(), Instant.now(), "work_order", data.workOrderId(), eventType, payload)));
    }

    private void dispatch() {
        outboxPoller.tick();
    }

    private int notificationsFor(UUID recipient) {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE recipient_id = ?", Integer.class, recipient);
        return count == null ? 0 : count;
    }

    @Test
    void assignedEvent_notifiesTechnicianAndContractorManager() {
        publish("wo.assigned", payload("ASSIGNED"));
        dispatch();

        assertThat(notificationsFor(data.techId())).isEqualTo(1);
        assertThat(notificationsFor(data.managerId())).isEqualTo(1);
        assertThat(notificationsFor(data.dispatcherId())).isZero();
        assertThat(notificationsFor(data.opsHeadId())).isZero();
    }

    @Test
    void repeatedAssignedEvent_deduplicated_noDuplicateRows() {
        publish("wo.assigned", payload("ASSIGNED"));
        dispatch();
        publish("wo.assigned", payload("ASSIGNED")); // новое событие, тот же факт
        dispatch();

        assertThat(notificationsFor(data.techId())).isEqualTo(1);
        assertThat(notificationsFor(data.managerId())).isEqualTo(1);
    }

    @Test
    void closedEvent_notifiesOnlyDirectorOfTheSameStore() {
        publish("wo.closed", payload("CLOSED"));
        dispatch();

        assertThat(notificationsFor(data.directorId())).isEqualTo(1);
        assertThat(notificationsFor(data.otherDirectorId())).isZero();
        assertThat(notificationsFor(data.techId())).isZero();
    }

    @Test
    void slaBreached_notifiesDispatchersAndOperationsHead_perTimerKind() {
        publish("wo.sla_breached", withKind(payload("ASSIGNED"), "REACTION"));
        dispatch();

        assertThat(notificationsFor(data.dispatcherId())).isEqualTo(1);
        assertThat(notificationsFor(data.opsHeadId())).isEqualTo(1);

        // RESOLUTION — другой факт: доставляется тоже
        publish("wo.sla_breached", withKind(payload("ASSIGNED"), "RESOLUTION"));
        dispatch();

        assertThat(notificationsFor(data.dispatcherId())).isEqualTo(2);
        // повтор REACTION не дублируется
        publish("wo.sla_breached", withKind(payload("ASSIGNED"), "REACTION"));
        dispatch();
        assertThat(notificationsFor(data.dispatcherId())).isEqualTo(2);
    }

    @Test
    void rejectedEvent_notifiesContractorManagerAndDispatcher() {
        publish("wo.rejected", payload("REOPENED"));
        dispatch();

        assertThat(notificationsFor(data.managerId())).isEqualTo(1);
        assertThat(notificationsFor(data.dispatcherId())).isEqualTo(1);
        assertThat(notificationsFor(data.techId())).isZero();
    }

    @Test
    void acceptedEvent_notifiesOnlyTechnician() {
        publish("wo.accepted", payload("ACCEPTED"));
        dispatch();

        assertThat(notificationsFor(data.techId())).isEqualTo(1);
        assertThat(notificationsFor(data.managerId())).isZero();
    }

    @Test
    void missingWorkOrder_doesNotBlockDispatch_whenPayloadComplete() {
        UUID deletedWo = UUID.randomUUID();
        tx.executeWithoutResult(s -> eventPublisher.publish(new DomainEvent(
                UUID.randomUUID(), Instant.now(), "work_order", deletedWo, "wo.assigned", payload("ASSIGNED"))));

        dispatch();

        // событие обработано, уведомления созданы по данным payload
        var processed = outboxRepository.findAll().getFirst().status();
        assertThat(processed).isEqualTo("PROCESSED");
        assertThat(notificationsFor(data.techId())).isEqualTo(1);
    }

    private Map<String, Object> withKind(Map<String, Object> payload, String kind) {
        payload.put("timerKind", kind);
        return payload;
    }
}
