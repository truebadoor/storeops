package ru.storeops.core.contracting.application.dto;

import java.util.Map;
import java.util.UUID;
import ru.storeops.core.contracting.domain.Priority;

/** Представление SLA-политики (ответ API). */
public record SlaPolicyView(
        UUID id,
        String code,
        String name,
        Priority priority,
        long reactionMinutes,
        long arrivalMinutes,
        long resolutionMinutes,
        Map<String, Object> workingHours,
        String status) {
}
