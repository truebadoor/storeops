package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.domain.DomainEvent;

/**
 * Polling dispatcher of the outbox: claims pending events and hands them to in-process
 * {@link DomainEventHandler}s; failures are retried with backoff, exhausted events are
 * marked FAILED. Run manually in tests via {@link #tick()}; in production it is driven
 * by {@code OutboxScheduler} (storeops.jobs.enabled).
 */
public class OutboxPoller {

    public static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_SIZE = 100;
    private static final Duration DEFAULT_BACKOFF = Duration.ofSeconds(5);
    private static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);

    private final OutboxRecordRepository repository;
    private final List<DomainEventHandler> handlers;
    private final ClockPort clock;
    private Duration backoff = DEFAULT_BACKOFF;

    public OutboxPoller(OutboxRecordRepository repository, List<DomainEventHandler> handlers) {
        this(repository, handlers, new ru.storeops.core.shared.infrastructure.config.SystemClock());
    }

    public OutboxPoller(OutboxRecordRepository repository, List<DomainEventHandler> handlers, ClockPort clock) {
        this.repository = repository;
        this.handlers = handlers;
        this.clock = clock;
    }

    public void setBackoff(Duration backoff) {
        this.backoff = backoff;
    }

    /** One polling cycle. Public for deterministic tests. */
    @Transactional
    public void tick() {
        Instant now = clock.now();
        List<OutboxRecord> batch = repository.lockPendingBatch(now, BATCH_SIZE);
        for (OutboxRecord record : batch) {
            try {
                DomainEvent event = deserialize(record);
                for (DomainEventHandler handler : handlers) {
                    if (handler.supportedEventTypes().isEmpty()
                            || handler.supportedEventTypes().contains(event.type())) {
                        handler.handle(event);
                    }
                }
                record.markProcessed(clock.now());
                // явное сохранение: сущность detached при вызове tick() вне прокси-транзакции
                repository.save(record);
            } catch (Exception ex) {
                log.warn("Outbox dispatch failed for event {} (attempt {}): {}",
                        record.id(), record.attempts() + 1, ex.getMessage());
                if (record.attempts() + 1 >= MAX_ATTEMPTS) {
                    record.markFailed(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                } else {
                    record.markRetry(now, effectiveBackoff(record.attempts() + 1),
                            ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                }
                repository.save(record);
            }
        }
    }

    private Duration effectiveBackoff(int attempt) {
        var scaled = backoff.multipliedBy((long) Math.pow(2, attempt - 1));
        return scaled.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : scaled;
    }

    @SuppressWarnings("unchecked")
    private DomainEvent deserialize(OutboxRecord record) {
        Map<String, Object> envelope = record.payload();
        return new DomainEvent(
                UUID.fromString((String) envelope.get("eventId")),
                Instant.parse((String) envelope.get("occurredAt")),
                record.aggregateType(),
                UUID.fromString(record.aggregateId()),
                record.eventType(),
                (Map<String, Object>) envelope.getOrDefault("payload", java.util.Map.of()));
    }
}
