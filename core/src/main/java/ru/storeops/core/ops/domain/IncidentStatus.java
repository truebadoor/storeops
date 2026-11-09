package ru.storeops.core.ops.domain;

/** Статус инцидента (CHECK в БД V1). */
public enum IncidentStatus {
    REGISTERED,
    IN_PROGRESS,
    RESOLVED,
    CANCELLED
}
