package ru.storeops.core.flow.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA model of the transactional outbox table. */
@Entity
@Table(name = "outbox")
public class OutboxRecord {

    @Id
    private UUID id;

    @Column(name = "aggregate_type", nullable = false)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "status", nullable = false)
    private String status = "NEW";

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    protected OutboxRecord() {
    }

    public static OutboxRecord newRecord(UUID id, String aggregateType, UUID aggregateId,
                                         String eventType, Map<String, Object> payload, Instant now) {
        OutboxRecord record = new OutboxRecord();
        record.id = id;
        record.aggregateType = aggregateType;
        record.aggregateId = aggregateId.toString();
        record.eventType = eventType;
        record.payload = payload;
        record.status = "NEW";
        record.attempts = 0;
        record.nextAttemptAt = now;
        record.createdAt = now;
        return record;
    }

    public UUID id() {
        return id;
    }

    public String aggregateType() {
        return aggregateType;
    }

    public String aggregateId() {
        return aggregateId;
    }

    public String eventType() {
        return eventType;
    }

    public Map<String, Object> payload() {
        return payload;
    }

    public String status() {
        return status;
    }

    public int attempts() {
        return attempts;
    }

    public Instant nextAttemptAt() {
        return nextAttemptAt;
    }

    public String lastError() {
        return lastError;
    }

    public Instant processedAt() {
        return processedAt;
    }

    public void markProcessed(Instant at) {
        this.status = "PROCESSED";
        this.processedAt = at;
    }

    public void markRetry(Instant at, Duration backoff, String error) {
        this.status = "NEW";
        this.attempts = this.attempts + 1;
        this.nextAttemptAt = at.plus(backoff);
        this.lastError = error;
    }

    public void markFailed(String error) {
        this.status = "FAILED";
        this.lastError = error;
    }
}
