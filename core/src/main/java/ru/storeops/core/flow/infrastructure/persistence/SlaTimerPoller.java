package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Poller SLA-таймеров (по образцу {@link OutboxPoller}):
 * <ol>
 *   <li>нарушение: ACTIVE с due_at &le; now → WorkOrderPort.markSlaBreached (ops публикует
 *   wo.sla_breached) + таймер BREACHED, breached_at, escalated_level = 1;</li>
 *   <li>эскалация: BREACHED уровня 1 с breached_at старше storeops.sla.escalation-after-hours
 *   → WorkOrderPort.markSlaEscalated(уровень 2, ops публикует wo.sla_escalated) + уровень 2.</li>
 * </ol>
 * Выборки FOR UPDATE SKIP LOCKED — идемпотентен: повторный tick не дублирует ни breach,
 * ни эскалацию (граница нарушения включительная: due_at == now — нарушение).
 * В тестах tick() вызывается вручную; в проде — {@code SlaScheduler}.
 */
public class SlaTimerPoller {

    private static final int BATCH_SIZE = 200;
    private static final Logger log = LoggerFactory.getLogger(SlaTimerPoller.class);

    private final SlaTimerRepository timers;
    private final WorkOrderPort workOrderPort;
    private final ClockPort clock;
    private final Duration escalationAfter;

    public SlaTimerPoller(SlaTimerRepository timers, WorkOrderPort workOrderPort,
                          ClockPort clock, Duration escalationAfter) {
        this.timers = timers;
        this.workOrderPort = workOrderPort;
        this.clock = clock;
        this.escalationAfter = escalationAfter == null ? Duration.ofHours(2) : escalationAfter;
    }

    /** Один цикл проверки; публичный для детерминированных тестов. */
    @Transactional
    public void tick() {
        Instant now = clock.now();

        for (SlaTimer timer : timers.lockDueBatch(now, BATCH_SIZE)) {
            try {
                workOrderPort.markSlaBreached(timer.workOrderId(), timer.kind().name());
                timer.markBreached(now);
                timers.save(timer);
            } catch (Exception ex) {
                log.warn("Не удалось зафиксировать нарушение SLA {} наряда {}: {}",
                        timer.kind(), timer.workOrderId(), ex.getMessage());
            }
        }

        Instant escalationThreshold = now.minus(escalationAfter);
        for (SlaTimer timer : timers.lockEscalatableBatch(escalationThreshold, BATCH_SIZE)) {
            try {
                workOrderPort.markSlaEscalated(timer.workOrderId(), timer.kind().name(), 2);
                timer.escalate(2);
                timers.save(timer);
            } catch (Exception ex) {
                log.warn("Не удалось эскалировать SLA {} наряда {}: {}",
                        timer.kind(), timer.workOrderId(), ex.getMessage());
            }
        }
    }
}
