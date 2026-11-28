package ru.storeops.core.fulfillment.domain;

/** Visit lifecycle ({@code visit.status}). */
public enum VisitStatus {
    IN_PROGRESS,
    COMPLETED,
    /** #285: наряд переназначен или отменён до сдачи — визит прерван (checkoutAt = момент прерывания). */
    INTERRUPTED
}
