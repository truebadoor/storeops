package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.UUID;

/** SLA-таймер наряда для API (OpenAPI SlaTimerView; агрегат flow-контекста). */
public record SlaTimerSnapshot(
        UUID id,
        String kind,
        Instant dueAt,
        String status,
        int escalatedLevel,
        Instant breachedAt) {
}
