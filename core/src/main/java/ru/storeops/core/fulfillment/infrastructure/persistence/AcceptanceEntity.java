package ru.storeops.core.fulfillment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Acceptance;
import ru.storeops.core.fulfillment.domain.AcceptanceDecision;

/** JPA model of {@code acceptance} (decision history, several per work order after reopen). */
@Entity
@Table(name = "acceptance")
public class AcceptanceEntity {

    @Id
    private UUID id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "decision", nullable = false)
    private String decision;

    @Column(name = "comment")
    private String comment;

    @Column(name = "decided_by", nullable = false)
    private UUID decidedBy;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    protected AcceptanceEntity() {
    }

    static AcceptanceEntity fromDomain(Acceptance acceptance) {
        AcceptanceEntity entity = new AcceptanceEntity();
        entity.id = acceptance.id();
        entity.workOrderId = acceptance.workOrderId();
        entity.decision = acceptance.decision().name();
        entity.comment = acceptance.comment();
        entity.decidedBy = acceptance.decidedBy();
        entity.decidedAt = acceptance.decidedAt();
        return entity;
    }

    Acceptance toDomain() {
        return Acceptance.create(id, workOrderId, AcceptanceDecision.valueOf(decision), comment,
                decidedBy, decidedAt);
    }
}
