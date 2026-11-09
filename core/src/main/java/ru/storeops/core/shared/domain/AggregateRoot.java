package ru.storeops.core.shared.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Base class for aggregate roots. Aggregates collect domain events while business
 * methods run; the application layer publishes them to the outbox within the same
 * transaction after saving.
 */
public abstract class AggregateRoot {

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    /** Identifier of the aggregate root. */
    public abstract UUID id();

    protected void registerEvent(DomainEvent event) {
        domainEvents.add(event);
    }

    /** Returns accumulated events and clears the buffer. */
    public List<DomainEvent> pullDomainEvents() {
        var snapshot = List.copyOf(domainEvents);
        domainEvents.clear();
        return Collections.unmodifiableList(snapshot);
    }
}
