package ru.storeops.core.ops.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-модель wo_status_history (append-only история статусов наряда). */
@Entity
@Table(name = "wo_status_history")
public class WoStatusHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "from_status")
    private String fromStatus;

    @Column(name = "to_status", nullable = false)
    private String toStatus;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "comment")
    private String comment;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    protected WoStatusHistoryEntity() {
    }

    static WoStatusHistoryEntity of(UUID workOrderId, String fromStatus, String toStatus,
                                    UUID actorUserId, String comment, Instant occurredAt) {
        WoStatusHistoryEntity entity = new WoStatusHistoryEntity();
        entity.workOrderId = workOrderId;
        entity.fromStatus = fromStatus;
        entity.toStatus = toStatus;
        entity.actorUserId = actorUserId;
        entity.comment = comment;
        entity.occurredAt = occurredAt;
        return entity;
    }

    public Long id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public String fromStatus() {
        return fromStatus;
    }

    public String toStatus() {
        return toStatus;
    }

    public UUID actorUserId() {
        return actorUserId;
    }

    public String comment() {
        return comment;
    }

    public Instant occurredAt() {
        return occurredAt;
    }
}
