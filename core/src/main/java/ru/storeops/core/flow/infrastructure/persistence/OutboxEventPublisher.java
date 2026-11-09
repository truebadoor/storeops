package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.DomainEvent;

/**
 * Outbox adapter of {@link EventPublisher}: writes events into the outbox table
 * inside the caller's transaction (atomic "state change + event" guarantee).
 * The Kafka publisher will replace this bean under {@code EVENTS_MODE=kafka}.
 */
@Component
@ConditionalOnProperty(prefix = "storeops.events", name = "mode", havingValue = "outbox-poller", matchIfMissing = true)
public class OutboxEventPublisher implements EventPublisher {

    private final OutboxRecordRepository repository;
    private final ClockPort clock;

    public OutboxEventPublisher(OutboxRecordRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(DomainEvent... events) {
        Instant now = clock.now();
        for (DomainEvent event : events) {
            repository.save(OutboxRecord.newRecord(
                    event.eventId(),
                    event.aggregateType(),
                    event.aggregateId(),
                    event.type(),
                    serialize(event),
                    now));
        }
    }

    private Map<String, Object> serialize(DomainEvent event) {
        Map<String, Object> envelope = new HashMap<>();
        envelope.put("eventId", event.eventId().toString());
        envelope.put("occurredAt", event.occurredAt().toString());
        envelope.put("aggregateType", event.aggregateType());
        envelope.put("aggregateId", event.aggregateId().toString());
        envelope.put("type", event.type());
        envelope.put("payload", event.payload() == null ? Map.of() : event.payload());
        return envelope;
    }
}
