package ru.storeops.core.flow.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.ops.application.dto.SlaTimerSnapshot;
import ru.storeops.core.ops.application.port.SlaTimerLookupPort;

/**
 * Реализация published-language порта {@link SlaTimerLookupPort} для ops:
 * SLA-таймеры наряда для детального вида (openapi WorkOrderView.slaTimers).
 */
@Component
public class SlaTimerLookupAdapter implements SlaTimerLookupPort {

    private final SlaTimerRepository timers;

    public SlaTimerLookupAdapter(SlaTimerRepository timers) {
        this.timers = timers;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SlaTimerSnapshot> findByWorkOrderId(UUID workOrderId) {
        return timers.findByWorkOrderId(workOrderId).stream()
                .map(timer -> new SlaTimerSnapshot(timer.id(), timer.kind().name(), timer.dueAt(),
                        timer.status().name(), timer.escalatedLevel(), timer.breachedAt()))
                .toList();
    }
}
