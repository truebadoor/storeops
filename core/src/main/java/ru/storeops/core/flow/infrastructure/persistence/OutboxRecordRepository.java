package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRecordRepository extends JpaRepository<OutboxRecord, UUID> {

    /**
     * Claims a pending batch with row-level locks; SKIP LOCKED lets several core
     * replicas poll the same table without contention (single-VM MVP has 2 replicas).
     */
    @Query(value = """
            SELECT * FROM outbox
            WHERE status = 'NEW' AND next_attempt_at <= :now
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxRecord> lockPendingBatch(@Param("now") Instant now, @Param("limit") int limit);
}
