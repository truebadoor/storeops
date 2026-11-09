package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Acceptance;
import ru.storeops.core.fulfillment.domain.AcceptanceDecision;

/** Acceptance decision representation (openapi: AcceptanceView). */
public record AcceptanceView(
        UUID id,
        UUID workOrderId,
        AcceptanceDecision decision,
        String comment,
        UUID decidedBy,
        Instant decidedAt) {

    public static AcceptanceView from(Acceptance acceptance) {
        return new AcceptanceView(acceptance.id(), acceptance.workOrderId(), acceptance.decision(),
                acceptance.comment(), acceptance.decidedBy(), acceptance.decidedAt());
    }
}
