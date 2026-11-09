package ru.storeops.core.ops.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-модель incident (схема V1). */
@Entity
@Table(name = "incident")
public class IncidentEntity {

    @Id
    private UUID id;

    @Column(name = "network_id", nullable = false)
    private UUID networkId;

    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    @Column(name = "equipment_id")
    private UUID equipmentId;

    @Column(name = "sensor_id")
    private UUID sensorId;

    @Column(name = "source", nullable = false)
    private String source;

    @Column(name = "category", nullable = false)
    private String category;

    @Column(name = "priority", nullable = false)
    private String priority;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "registered_by")
    private UUID registeredBy;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected IncidentEntity() {
    }

    /** Заполнение идентификационных полей (persistence-адаптер). */
    void setIdentity(UUID id, UUID networkId, UUID storeId, UUID equipmentId, UUID sensorId) {
        this.id = id;
        this.networkId = networkId;
        this.storeId = storeId;
        this.equipmentId = equipmentId;
        this.sensorId = sensorId;
    }

    /** Заполнение бизнес-полей (persistence-адаптер). */
    void setAll(String source, String category, String priority, String description, String status,
                UUID registeredBy, Instant registeredAt, Instant resolvedAt, Instant createdAt, Instant updatedAt) {
        this.source = source;
        this.category = category;
        this.priority = priority;
        this.description = description;
        this.status = status;
        this.registeredBy = registeredBy;
        this.registeredAt = registeredAt;
        this.resolvedAt = resolvedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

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

    public String source() {
        return source;
    }

    public String category() {
        return category;
    }

    public String priority() {
        return priority;
    }

    public String description() {
        return description;
    }

    public String status() {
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
}
