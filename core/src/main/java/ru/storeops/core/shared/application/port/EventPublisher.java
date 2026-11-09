package ru.storeops.core.shared.application.port;

import ru.storeops.core.shared.domain.DomainEvent;

/** Driven port for publishing domain events. Production adapter: transactional outbox. */
public interface EventPublisher {

    /**
     * Persists events inside the caller's transaction (outbox pattern). Handlers are
     * dispatched later by the poller.
     */
    void publish(DomainEvent... events);
}
