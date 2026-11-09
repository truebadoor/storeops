package ru.storeops.core.identity.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA-модель append-only таблицы audit_log (UPDATE/DELETE блокирует триггер БД). */
@Entity
@Table(name = "audit_log")
public class AuditEntryRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "actor_username")
    private String actorUsername;

    @Column(name = "action", nullable = false)
    private String action;

    @Column(name = "entity_type", nullable = false)
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @Column(name = "network_id")
    private UUID networkId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb")
    private Map<String, Object> payload;

    protected AuditEntryRecord() {
    }

    public Long id() {
        return id;
    }

    public Instant occurredAt() {
        return occurredAt;
    }

    public UUID actorUserId() {
        return actorUserId;
    }

    public String actorUsername() {
        return actorUsername;
    }

    public String action() {
        return action;
    }

    public String entityType() {
        return entityType;
    }

    public String entityId() {
        return entityId;
    }

    public UUID networkId() {
        return networkId;
    }

    public Map<String, Object> payload() {
        return payload;
    }

    // --- мутация только для записи новых строк ---------------------------

    public void occurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public void actorUserId(UUID actorUserId) {
        this.actorUserId = actorUserId;
    }

    public void actorUsername(String actorUsername) {
        this.actorUsername = actorUsername;
    }

    public void action(String action) {
        this.action = action;
    }

    public void entityType(String entityType) {
        this.entityType = entityType;
    }

    public void entityId(String entityId) {
        this.entityId = entityId;
    }

    public void networkId(UUID networkId) {
        this.networkId = networkId;
    }

    public void payload(Map<String, Object> payload) {
        this.payload = payload;
    }
}
