package ru.storeops.core.flow.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;

/** JPA-модель sla_timer (UNIQUE (work_order_id, kind) в БД). */
@Entity
@Table(name = "sla_timer")
public class SlaTimerRecord {

    @Id
    private UUID id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "escalated_level", nullable = false)
    private int escalatedLevel;

    @Column(name = "breached_at")
    private Instant breachedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SlaTimerRecord() {
    }

    public static SlaTimerRecord fromDomain(SlaTimer timer) {
        SlaTimerRecord record = new SlaTimerRecord();
        record.id = timer.id();
        record.workOrderId = timer.workOrderId();
        record.kind = timer.kind().name();
        record.dueAt = timer.dueAt();
        record.status = timer.status().name();
        record.escalatedLevel = timer.escalatedLevel();
        record.breachedAt = timer.breachedAt();
        record.createdAt = timer.createdAt();
        return record;
    }

    public SlaTimer toDomain() {
        return SlaTimer.restore(id, workOrderId, TimerKind.of(kind), dueAt,
                SlaTimerStatus.valueOf(status), escalatedLevel, breachedAt, createdAt);
    }
}
