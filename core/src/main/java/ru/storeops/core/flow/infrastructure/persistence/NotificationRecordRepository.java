package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRecordRepository extends JpaRepository<NotificationRecord, UUID> {

    @Query("""
            select n from NotificationRecord n
            where n.recipientId = :recipientId
              and (:unreadOnly = false or n.readAt is null)
            """)
    Page<NotificationRecord> search(@Param("recipientId") UUID recipientId,
                                    @Param("unreadOnly") boolean unreadOnly, Pageable pageable);

    @Query("select count(n) from NotificationRecord n where n.recipientId = :recipientId and n.readAt is null")
    long countUnread(@Param("recipientId") UUID recipientId);

    @Query("""
            select (count(n) > 0) from NotificationRecord n
            where n.recipientId = :recipientId and n.eventType = :eventType and n.entityId = :entityId
            """)
    boolean existsDuplicate(@Param("recipientId") UUID recipientId,
                            @Param("eventType") String eventType, @Param("entityId") String entityId);

    @Modifying
    @Query("""
            update NotificationRecord n set n.readAt = :now
            where n.recipientId = :recipientId and n.readAt is null
            """)
    int markAllRead(@Param("recipientId") UUID recipientId, @Param("now") Instant now);
}
