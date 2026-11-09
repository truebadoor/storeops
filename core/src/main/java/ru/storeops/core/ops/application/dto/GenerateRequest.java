package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Тело POST /api/pm-plans/{id}/generate. Пустые storeIds = все активные магазины сети плана. */
public record GenerateRequest(
        List<UUID> storeIds,
        Instant plannedWindowFrom,
        Instant plannedWindowTo) {
}
