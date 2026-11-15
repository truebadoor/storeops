package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

/** Тело POST /api/work-orders/{id}/reassign (openapi: plannedWindowFrom/To, #81). */
public record ReassignRequest(
        @NotNull UUID contractorId,
        UUID technicianId,
        Instant plannedWindowFrom,
        Instant plannedWindowTo,
        String comment) {
}
