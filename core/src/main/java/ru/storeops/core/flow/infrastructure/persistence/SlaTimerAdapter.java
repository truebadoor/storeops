package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Реализация порта SLA-таймеров (потребитель — ops). Инвариант «один таймер на
 * (work_order_id, kind)» обеспечивается UNIQUE в БД: schedule заменяет набор — новые
 * kind вставляются активными, существующие сбрасываются в ACTIVE с новым сроком
 * (эскалация и факт нарушения аннулируются), kind вне нового набора — CANCELLED.
 */
@Component
public class SlaTimerAdapter implements SlaTimerPort {

    private final SlaTimerRepository timers;
    private final ClockPort clock;

    public SlaTimerAdapter(SlaTimerRepository timers, ClockPort clock) {
        this.timers = timers;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void schedule(UUID workOrderId, List<SlaTimerSpec> specs) {
        Map<TimerKind, SlaTimerSpec> byKind = new LinkedHashMap<>();
        for (SlaTimerSpec spec : specs == null ? List.<SlaTimerSpec>of() : specs) {
            TimerKind kind = TimerKind.of(spec.kind());
            if (byKind.put(kind, spec) != null) {
                throw new DomainRuleViolationException(
                        "Повторяющийся тип SLA-таймера в наборе: " + kind);
            }
        }
        Map<TimerKind, SlaTimer> existing = new LinkedHashMap<>();
        for (SlaTimer timer : timers.findByWorkOrderId(workOrderId)) {
            existing.put(timer.kind(), timer);
        }
        Instant now = clock.now();

        for (Map.Entry<TimerKind, SlaTimerSpec> entry : byKind.entrySet()) {
            SlaTimer timer = existing.get(entry.getKey());
            if (timer == null) {
                timers.save(SlaTimer.schedule(workOrderId, entry.getKey(), entry.getValue().dueAt(), now));
            } else {
                timer.reschedule(entry.getValue().dueAt(), now);
                timers.save(timer);
            }
        }
        Set<TimerKind> freshKinds = new HashSet<>(byKind.keySet());
        for (SlaTimer stale : existing.values()) {
            if (stale.status() == SlaTimerStatus.ACTIVE && !freshKinds.contains(stale.kind())) {
                stale.cancel();
                timers.save(stale);
            }
        }
    }

    @Override
    @Transactional
    public void cancelAll(UUID workOrderId) {
        for (SlaTimer timer : timers.findByWorkOrderId(workOrderId)) {
            if (timer.status() == SlaTimerStatus.ACTIVE) {
                timer.cancel();
                timers.save(timer);
            }
        }
    }

    @Override
    @Transactional
    public void markMet(UUID workOrderId, String kind) {
        // Отсутствующий или уже закрытый таймер — no-op (ops вызывает безусловно при ack/checkin/submit)
        timers.findByWorkOrderIdAndKind(workOrderId, TimerKind.of(kind)).ifPresent(timer -> {
            if (timer.status() == SlaTimerStatus.ACTIVE) {
                timer.markMet();
                timers.save(timer);
            }
        });
    }
}
