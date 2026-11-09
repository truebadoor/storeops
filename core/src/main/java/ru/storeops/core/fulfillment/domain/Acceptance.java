package ru.storeops.core.fulfillment.domain;

import java.time.Instant;
import java.util.UUID;

/** Store director decision on a submitted work order ({@code acceptance}); kept as history —
 * after reopen there may be several rows per work order. */
public class Acceptance {

    private final UUID id;
    private final UUID workOrderId;
    private final AcceptanceDecision decision;
    private final String comment;
    private final UUID decidedBy;
    private final Instant decidedAt;

    private Acceptance(UUID id, UUID workOrderId, AcceptanceDecision decision, String comment,
                       UUID decidedBy, Instant decidedAt) {
        this.id = id;
        this.workOrderId = workOrderId;
        this.decision = decision;
        this.comment = comment;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
    }

    public static Acceptance create(UUID id, UUID workOrderId, AcceptanceDecision decision,
                                    String comment, UUID decidedBy, Instant decidedAt) {
        if (decision == null) {
            throw new IllegalArgumentException("Решение приёмки обязательно (ACCEPTED | REJECTED)");
        }
        return new Acceptance(id, workOrderId, decision, comment, decidedBy, decidedAt);
    }

    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public AcceptanceDecision decision() {
        return decision;
    }

    public String comment() {
        return comment;
    }

    public UUID decidedBy() {
        return decidedBy;
    }

    public Instant decidedAt() {
        return decidedAt;
    }
}
