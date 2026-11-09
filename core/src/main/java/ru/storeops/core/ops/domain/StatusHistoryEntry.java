package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.UUID;

/** История статусов наряда (read model c БД-идентификатором, bigserial). */
public record StatusHistoryEntry(
        long id,
        WorkOrderStatus fromStatus,
        WorkOrderStatus toStatus,
        UUID actorUserId,
        String comment,
        Instant occurredAt) {
}
