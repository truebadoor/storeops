package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Тело POST /api/work-orders/{id}/reassign. */
public record ReassignRequest(
        @NotNull UUID contractorId,
        UUID technicianId,
        String comment) {
}
