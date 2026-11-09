package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SlaTimerRecordRepository extends JpaRepository<SlaTimerRecord, UUID> {

    List<SlaTimerRecord> findByWorkOrderId(UUID workOrderId);

    Optional<SlaTimerRecord> findByWorkOrderIdAndKind(UUID workOrderId, String kind);

    /** Активные таймеры с наступившим сроком (due_at &le; now); SKIP LOCKED — параллельные poller'ы. */
    @Query(value = """
            SELECT * FROM sla_timer
            WHERE status = 'ACTIVE' AND due_at <= :now
            ORDER BY due_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SlaTimerRecord> lockDueBatch(@Param("now") Instant now, @Param("limit") int limit);

    /** Нарушенные таймеры уровня 1, «созревшие» для эскалации; SKIP LOCKED. */
    @Query(value = """
            SELECT * FROM sla_timer
            WHERE status = 'BREACHED' AND escalated_level = 1 AND breached_at <= :threshold
            ORDER BY breached_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SlaTimerRecord> lockEscalatableBatch(@Param("threshold") Instant threshold, @Param("limit") int limit);
}
