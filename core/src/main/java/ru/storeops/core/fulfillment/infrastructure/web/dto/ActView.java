package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.ActStatus;

/** Act representation (openapi: ActView). */
public record ActView(
        UUID id,
        UUID workOrderId,
        String number,
        BigDecimal amount,
        String currency,
        ActStatus status,
        Map<String, Object> payload,
        Instant createdAt,
        Instant confirmedAt,
        UUID confirmedBy) {

    public static ActView from(Act act) {
        return new ActView(act.id(), act.workOrderId(), act.number(), act.amount(), act.currency(),
                act.status(), act.payload(), act.createdAt(), act.confirmedAt(), act.confirmedBy());
    }
}
