package ru.storeops.core.contracting.application.dto;

import java.util.UUID;

/** Cross-context view of an SLA policy (published language of contracting). */
public record SlaPolicySnapshot(
        UUID id,
        String code,
        String name,
        String priority,
        long reactionMinutes,
        long arrivalMinutes,
        long resolutionMinutes) {
}
