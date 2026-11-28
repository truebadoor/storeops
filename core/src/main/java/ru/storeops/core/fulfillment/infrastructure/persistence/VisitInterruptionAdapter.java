package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ru.storeops.core.fulfillment.domain.port.VisitRepository;
import ru.storeops.core.ops.application.port.VisitInterruptionPort;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Adapter of {@link VisitInterruptionPort}: прерывает активные (IN_PROGRESS) визиты наряда —
 * статус INTERRUPTED, checkout_at = момент прерывания (#285). Вызывается ops в одной
 * транзакции с переходом наряда (reassign/cancel, каскад отмены инцидента).
 */
@Component
public class VisitInterruptionAdapter implements VisitInterruptionPort {

    private final VisitRepository visits;
    private final ClockPort clock;

    public VisitInterruptionAdapter(VisitRepository visits, ClockPort clock) {
        this.visits = visits;
        this.clock = clock;
    }

    @Override
    public void interruptActiveVisits(UUID workOrderId) {
        Instant now = clock.now();
        for (var visit : visits.findActiveByWorkOrder(workOrderId)) {
            visit.interrupt(now);
            visits.save(visit);
        }
    }
}
