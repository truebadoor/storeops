package ru.storeops.core.flow.domain;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * SLA-таймер наряда: один на (work_order_id, kind) — UNIQUE в БД. Планируется ops
 * при назначении/переназначении/отклонении (замена набора), поднимается flow-поллером
 * при due_at &le; now. Факт нарушения/эскалации как событие публикует ops
 * ({@code wo.sla_breached}/{@code wo.sla_escalated} через WorkOrderPort).
 *
 * <p>Жизненный цикл: ACTIVE &rarr; MET | BREACHED | CANCELLED; повторное расписание
 * (reschedule) возвращает таймер в ACTIVE с нулевым уровнем эскалации.
 */
public class SlaTimer {

    private final UUID id;
    private final UUID workOrderId;
    private final TimerKind kind;
    private Instant dueAt;
    private SlaTimerStatus status;
    private int escalatedLevel;
    private Instant breachedAt;
    private final Instant createdAt;

    private SlaTimer(UUID id, UUID workOrderId, TimerKind kind, Instant dueAt,
                     SlaTimerStatus status, int escalatedLevel, Instant breachedAt, Instant createdAt) {
        if (workOrderId == null) {
            throw new DomainRuleViolationException("SLA-таймер требует наряд");
        }
        if (dueAt == null) {
            throw new DomainRuleViolationException("SLA-таймер требует срок (dueAt)");
        }
        this.id = id == null ? UUID.randomUUID() : id;
        this.workOrderId = workOrderId;
        this.kind = kind;
        this.dueAt = dueAt;
        this.status = status;
        this.escalatedLevel = escalatedLevel;
        this.breachedAt = breachedAt;
        this.createdAt = createdAt == null ? dueAt : createdAt;
    }

    /** Новый активный таймер. */
    public static SlaTimer schedule(UUID workOrderId, TimerKind kind, Instant dueAt, Instant now) {
        return new SlaTimer(UUID.randomUUID(), workOrderId, kind, dueAt, SlaTimerStatus.ACTIVE, 0, null, now);
    }

    /** Восстановление из БД (адаптер persistence). */
    public static SlaTimer restore(UUID id, UUID workOrderId, TimerKind kind, Instant dueAt,
                                   SlaTimerStatus status, int escalatedLevel, Instant breachedAt, Instant createdAt) {
        return new SlaTimer(id, workOrderId, kind, dueAt, status, escalatedLevel, breachedAt, createdAt);
    }

    /**
     * Замена расписания (повторный {@code schedule} ops по тому же kind): таймер
     * возвращается в ACTIVE, эскалация и факт нарушения сбрасываются. Разрешён из любого
     * статуса — MET/CANCELLED/BREACHED-история того же kind не должна блокировать
     * переназначение/перезапуск SLA.
     */
    public void reschedule(Instant newDueAt, Instant now) {
        if (newDueAt == null) {
            throw new DomainRuleViolationException("SLA-таймер требует срок (dueAt)");
        }
        this.dueAt = newDueAt;
        this.status = SlaTimerStatus.ACTIVE;
        this.escalatedLevel = 0;
        this.breachedAt = null;
    }

    /** Нарушение срока: только из ACTIVE (идемпотентность обеспечивает выборка поллера). */
    public void markBreached(Instant now) {
        requireActive("Отметить нарушение можно только у активного таймера");
        this.status = SlaTimerStatus.BREACHED;
        this.breachedAt = now;
        this.escalatedLevel = 1;
    }

    /** SLA выполнен (acknowledged / check-in / submitted): только из ACTIVE. */
    public void markMet() {
        requireActive("Закрыть (MET) можно только активный таймер");
        this.status = SlaTimerStatus.MET;
    }

    /** Наряд отменён: только из ACTIVE. */
    public void cancel() {
        requireActive("Отменить можно только активный таймер");
        this.status = SlaTimerStatus.CANCELLED;
    }

    /**
     * Эскалация на следующий уровень (сейчас — 2): ровно один раз, только после нарушения.
     */
    public void escalate(int level) {
        if (status != SlaTimerStatus.BREACHED) {
            throw new DomainRuleViolationException("Эскалация возможна только после нарушения SLA");
        }
        if (level != escalatedLevel + 1) {
            throw new DomainRuleViolationException(
                    "Эскалация возможна только на следующий уровень (текущий %d)".formatted(escalatedLevel));
        }
        this.escalatedLevel = level;
    }

    private void requireActive(String message) {
        if (status != SlaTimerStatus.ACTIVE) {
            throw new DomainRuleViolationException(message + " (текущий статус %s)".formatted(status));
        }
    }

    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public TimerKind kind() {
        return kind;
    }

    public Instant dueAt() {
        return dueAt;
    }

    public SlaTimerStatus status() {
        return status;
    }

    public int escalatedLevel() {
        return escalatedLevel;
    }

    public Instant breachedAt() {
        return breachedAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public boolean isDue(Instant now) {
        return status == SlaTimerStatus.ACTIVE && !dueAt.isAfter(now);
    }
}
