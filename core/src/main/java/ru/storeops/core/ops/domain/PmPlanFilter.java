package ru.storeops.core.ops.domain;

import java.util.UUID;

/** Фильтр списка ППР-планов. */
public record PmPlanFilter(
        UUID networkId,
        Boolean isActive,
        PmPlanKind kind) {

    public static PmPlanFilter empty() {
        return new PmPlanFilter(null, null, null);
    }
}
