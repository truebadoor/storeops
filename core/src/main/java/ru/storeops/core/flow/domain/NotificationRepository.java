package ru.storeops.core.flow.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт репозитория уведомлений (реализация — infrastructure.persistence). */
public interface NotificationRepository {

    Notification save(Notification notification);

    Optional<Notification> findById(UUID id);

    /** Дедупликация: то же уведомление (получатель, тип события, сущность) уже создано. */
    boolean existsDuplicate(UUID recipientId, String eventType, String entityId);

    /** Свои уведомления, новые сверху; unreadOnly — только непрочитанные. */
    Page<Notification> search(UUID recipientId, boolean unreadOnly, Pageable pageable);

    long countUnread(UUID recipientId);

    /** Отметить все непрочитанные своими; возвращает количество изменённых. */
    int markAllRead(UUID recipientId, Instant now);
}
