package ru.storeops.core.ops.domain;

/** Вид периодичности ППР-плана (CHECK в БД V1). */
public enum PmPlanKind {
    MONTHLY,
    QUARTERLY,
    SEMI_ANNUAL,
    ANNUAL,
    CUSTOM
}
