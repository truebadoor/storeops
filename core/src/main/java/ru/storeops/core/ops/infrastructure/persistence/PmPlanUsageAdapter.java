package ru.storeops.core.ops.infrastructure.persistence;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.port.PmPlanUsagePort;
import ru.storeops.core.ops.domain.PmPlanRepository;

/** Реализация {@link PmPlanUsagePort} (ops → contracting): активные ППР-планы политики. */
@Component
@Transactional(readOnly = true)
class PmPlanUsageAdapter implements PmPlanUsagePort {

    private final PmPlanRepository plans;

    PmPlanUsageAdapter(PmPlanRepository plans) {
        this.plans = plans;
    }

    @Override
    public long countActiveBySlaPolicy(UUID slaPolicyId) {
        return plans.countActiveBySlaPolicy(slaPolicyId);
    }
}