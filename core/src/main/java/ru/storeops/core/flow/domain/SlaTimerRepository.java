package ru.storeops.core.flow.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Порт репозитория SLA-таймеров (реализация — infrastructure.persistence). */
public interface SlaTimerRepository {

    SlaTimer save(SlaTimer timer);

    List<SlaTimer> findByWorkOrderId(UUID workOrderId);

    Optional<SlaTimer> findByWorkOrderIdAndKind(UUID workOrderId, TimerKind kind);

    /**
     * Активные таймеры с наступившим сроком (due_at &le; now) с блокировкой строк;
     * SKIP LOCKED — безопасная параллельная работа нескольких экземпляров poller'а.
     */
    List<SlaTimer> lockDueBatch(Instant now, int limit);

    /**
     * Нарушенные таймеры уровня 1, требующие эскалации (breached_at &le; threshold),
     * с блокировкой строк (SKIP LOCKED).
     */
    List<SlaTimer> lockEscalatableBatch(Instant breachedBefore, int limit);
}
