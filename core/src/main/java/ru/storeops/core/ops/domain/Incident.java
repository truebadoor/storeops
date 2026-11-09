package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Инцидент. Регистрация (source=MANUAL) создаёт парный наряд origin=INCIDENT —
 * оркестрирует application-слой в одной транзакции (события incident.created + wo.created).
 */
public class Incident extends AggregateRoot {

    public static final String AGGREGATE_TYPE = "incident";

    private UUID id;
    private UUID networkId;
    private UUID storeId;
    private UUID equipmentId;
    private UUID sensorId;
    private IncidentSource source;
    private String category;
    private Priority priority;
    private String description;
    private IncidentStatus status;
    private UUID registeredBy;
    private Instant registeredAt;
    private Instant resolvedAt;
    private Instant createdAt;
    private Instant updatedAt;

    /** Регистрация инцидента в статусе REGISTERED; событие incident.created. */
    public static Incident register(UUID id, UUID networkId, UUID storeId, UUID equipmentId, UUID sensorId,
                                    IncidentSource source, String category, Priority priority, String description,
                                    UUID registeredBy, Instant now) {
        Incident incident = new Incident();
        incident.id = id;
        incident.networkId = networkId;
        incident.storeId = storeId;
        incident.equipmentId = equipmentId;
        incident.sensorId = sensorId;
        incident.source = source;
        incident.category = category;
        incident.priority = priority;
        incident.description = description;
        incident.status = IncidentStatus.REGISTERED;
        incident.registeredBy = registeredBy;
        incident.registeredAt = now;
        incident.createdAt = now;
        incident.updatedAt = now;
        incident.registerEvent(incident.event("incident.created"));
        return incident;
    }

    /** REGISTERED|IN_PROGRESS → CANCELLED. */
    public void cancel(UUID actorUserId, Instant now) {
        if (status != IncidentStatus.REGISTERED && status != IncidentStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException(
                    "Отмена инцидента недоступна: статус %s".formatted(status));
        }
        this.status = IncidentStatus.CANCELLED;
        this.updatedAt = now;
    }

    /** REGISTERED|IN_PROGRESS → RESOLVED (+resolved_at); вызывается при закрытии парного наряда. */
    public void resolve(Instant now) {
        if (status == IncidentStatus.CANCELLED || status == IncidentStatus.RESOLVED) {
            throw new DomainRuleViolationException(
                    "Закрытие инцидента недоступно: статус %s".formatted(status));
        }
        this.status = IncidentStatus.RESOLVED;
        this.resolvedAt = now;
        this.updatedAt = now;
    }

    private DomainEvent event(String type) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("incidentId", id.toString());
        payload.put("storeId", storeId.toString());
        payload.put("networkId", networkId.toString());
        payload.put("category", category);
        payload.put("priority", priority.name());
        payload.put("status", status.name());
        if (registeredBy != null) {
            payload.put("actorUserId", registeredBy.toString());
        }
        return new DomainEvent(UUID.randomUUID(), updatedAt, AGGREGATE_TYPE, id, type, payload);
    }

    @Override
    public UUID id() {
        return id;
    }

    public UUID networkId() {
        return networkId;
    }

    public UUID storeId() {
        return storeId;
    }

    public UUID equipmentId() {
        return equipmentId;
    }

    public UUID sensorId() {
        return sensorId;
    }

    public IncidentSource source() {
        return source;
    }

    public String category() {
        return category;
    }

    public Priority priority() {
        return priority;
    }

    public String description() {
        return description;
    }

    public IncidentStatus status() {
        return status;
    }

    public UUID registeredBy() {
        return registeredBy;
    }

    public Instant registeredAt() {
        return registeredAt;
    }

    public Instant resolvedAt() {
        return resolvedAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /** Восстановление агрегата из БД (persistence-адаптер). */
    public static Incident rehydrate(UUID id, UUID networkId, UUID storeId, UUID equipmentId, UUID sensorId,
                                     IncidentSource source, String category, Priority priority, String description,
                                     IncidentStatus status, UUID registeredBy, Instant registeredAt,
                                     Instant resolvedAt, Instant createdAt, Instant updatedAt) {
        Incident incident = new Incident();
        incident.id = id;
        incident.networkId = networkId;
        incident.storeId = storeId;
        incident.equipmentId = equipmentId;
        incident.sensorId = sensorId;
        incident.source = source;
        incident.category = category;
        incident.priority = priority;
        incident.description = description;
        incident.status = status;
        incident.registeredBy = registeredBy;
        incident.registeredAt = registeredAt;
        incident.resolvedAt = resolvedAt;
        incident.createdAt = createdAt;
        incident.updatedAt = updatedAt;
        return incident;
    }
}
