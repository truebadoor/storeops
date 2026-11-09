package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Запись истории статусов, накапливаемая внутри агрегата (append-only).
 * Строки с id — прочитанные из БД (см. {@link StatusHistoryEntry}); новые записи id не имеют.
 */
public record StatusChange(
        WorkOrderStatus from,
        WorkOrderStatus to,
        UUID actorUserId,
        String comment,
        Instant at) {
}
