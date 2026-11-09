package ru.storeops.core.flow.domain;

/** Статус SLA-таймера (CHECK в БД: ACTIVE, MET, BREACHED, CANCELLED). */
public enum SlaTimerStatus {
    ACTIVE,
    MET,
    BREACHED,
    CANCELLED
}
