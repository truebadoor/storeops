package ru.storeops.core.flow.application;

import java.util.Set;
import ru.storeops.core.shared.domain.DomainEvent;

/**
 * In-process consumer of domain events (notifications, audit, ...).
 *
 * <p>When Kafka appears (EVENTS_MODE switch), handlers become Kafka listeners — the
 * interface is the isolated replacement point (ADR-6).
 */
public interface DomainEventHandler {

    /** @return handled event types; empty set means all types. */
    Set<String> supportedEventTypes();

    void handle(DomainEvent event);
}
