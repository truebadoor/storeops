package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Integration contract of the transactional outbox (EVENTS_MODE=outbox-poller):
 * atomicity with the caller's transaction, dispatch by handlers, retry with backoff.
 */
@Import(OutboxIntegrationTest.OutboxTestConfiguration.class)
class OutboxIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    EventPublisher eventPublisher;

    @Autowired
    OutboxPoller poller;

    @Autowired
    OutboxRecordRepository repository;

    @Autowired
    RecordingHandler recordingHandler;

    @Autowired
    PlatformTransactionManager transactionManager;

    TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        repository.deleteAll();
        recordingHandler.received.clear();
    }

    @Test
    void publishedEventIsStoredAndDispatchedOnTick() {
        var event = sampleEvent("wo.created");

        tx.executeWithoutResult(status -> eventPublisher.publish(event));

        var pending = repository.findAll();
        assertThat(pending).hasSize(1);
        assertThat(pending.getFirst().status()).isEqualTo("NEW");
        assertThat(recordingHandler.received).isEmpty(); // not dispatched yet

        poller.tick();

        assertThat(recordingHandler.received).extracting(DomainEvent::type).containsExactly("wo.created");
        var processed = repository.findAll();
        assertThat(processed.getFirst().status()).isEqualTo("PROCESSED");
        assertThat(processed.getFirst().processedAt()).isNotNull();
    }

    @Test
    void eventIsNotStoredWhenCallerTransactionRollsBack() {
        tx.executeWithoutResult(status -> {
            eventPublisher.publish(sampleEvent("wo.created"));
            status.setRollbackOnly();
        });

        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void eventsDispatchedInCreationOrder() {
        var first = sampleEvent("wo.created");
        var second = sampleEvent("wo.assigned");

        tx.executeWithoutResult(status -> eventPublisher.publish(first, second));
        poller.tick();

        assertThat(recordingHandler.received).extracting(DomainEvent::type)
                .containsExactly("wo.created", "wo.assigned");
    }

    @Test
    void failingEventIsRetriedWithBackoffThenMarkedFailed() {
        var failing = sampleEvent("handler.explodes");

        tx.executeWithoutResult(status -> eventPublisher.publish(failing));

        poller.tick();
        var afterFirstAttempt = repository.findAll().getFirst();
        assertThat(afterFirstAttempt.status()).isEqualTo("NEW");
        assertThat(afterFirstAttempt.attempts()).isEqualTo(1);
        assertThat(afterFirstAttempt.nextAttemptAt()).isAfter(TestClockConfiguration.CLOCK.now());

        // до истечения backoff — не забирается (детерминированно по фиксированным часам)
        poller.tick();
        assertThat(repository.findAll().getFirst().attempts()).isEqualTo(1);

        // исчерпание попыток с продвижением часов за backoff — пометка FAILED
        for (int i = 2; i <= OutboxPoller.MAX_ATTEMPTS; i++) {
            TestClockConfiguration.CLOCK.advance(Duration.ofMinutes(10));
            poller.tick();
        }
        var exhausted = repository.findAll().getFirst();
        assertThat(exhausted.status()).isEqualTo("FAILED");
        assertThat(exhausted.lastError()).isNotBlank();
        assertThat(recordingHandler.received).isEmpty();
    }

    private DomainEvent sampleEvent(String type) {
        return new DomainEvent(UUID.randomUUID(), Instant.now(), "work_order",
                UUID.randomUUID(), type, Map.of("test", true));
    }

    static class RecordingHandler implements DomainEventHandler {
        final List<DomainEvent> received = new ArrayList<>();

        @Override
        public java.util.Set<String> supportedEventTypes() {
            return java.util.Set.of("wo.created", "wo.assigned");
        }

        @Override
        public void handle(DomainEvent event) {
            received.add(event);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class OutboxTestConfiguration {

        @Bean
        RecordingHandler recordingHandler() {
            return new RecordingHandler();
        }

        /** Handler that always fails — for the retry path. */
        @Bean
        DomainEventHandler explodingHandler() {
            return new DomainEventHandler() {
                @Override
                public java.util.Set<String> supportedEventTypes() {
                    return java.util.Set.of("handler.explodes");
                }

                @Override
                public void handle(DomainEvent event) {
                    throw new IllegalStateException("handler failure");
                }
            };
        }

        @Bean
        OutboxPoller outboxPoller(OutboxRecordRepository repository, RecordingHandler recordingHandler,
                                  DomainEventHandler explodingHandler) {
            // ТОЛЬКО тестовые хендлеры: полный контекст содержит бизнес-хендлеры (уведомления),
            // которые на голых тестовых событиях без payload-получателей помечают tx rollback-only
            return new OutboxPoller(repository, List.of(recordingHandler, explodingHandler), TestClockConfiguration.CLOCK);
        }
    }
}
