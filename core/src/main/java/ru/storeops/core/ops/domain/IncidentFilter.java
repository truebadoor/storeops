package ru.storeops.core.ops.domain;

import java.util.UUID;

/** Фильтр списка инцидентов. */
public record IncidentFilter(
        UUID networkId,
        UUID storeId,
        IncidentStatus status,
        Priority priority,
        String q) {

    public static IncidentFilter empty() {
        return new IncidentFilter(null, null, null, null, null);
    }
}
