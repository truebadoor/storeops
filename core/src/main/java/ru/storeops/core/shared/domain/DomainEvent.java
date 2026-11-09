package ru.storeops.core.shared.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Domain event emitted by an aggregate. Serialized into the transactional outbox and
 * dispatched to in-process handlers (notifications, audit) — the future Kafka replacement
 * point is isolated behind {@code EVENTS_MODE} (ADR-6/7).
 *
 * @param eventId       unique event id
 * @param occurredAt    when the business fact happened
 * @param aggregateType aggregate name, e.g. "work_order"
 * @param aggregateId   aggregate id
 * @param type          event type, dot-namespaced, e.g. "wo.assigned"
 * @param payload       event payload (JSON-serializable map)
 */
public record DomainEvent(
        UUID eventId,
        Instant occurredAt,
        String aggregateType,
        UUID aggregateId,
        String type,
        Map<String, Object> payload) {
}
