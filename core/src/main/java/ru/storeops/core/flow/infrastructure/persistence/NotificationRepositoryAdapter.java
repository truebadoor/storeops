package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.domain.Notification;
import ru.storeops.core.flow.domain.NotificationRepository;

/** Реализация доменного порта репозитория уведомлений на Spring Data. */
@Component
@Transactional
public class NotificationRepositoryAdapter implements NotificationRepository {

    private final NotificationRecordRepository data;

    public NotificationRepositoryAdapter(NotificationRecordRepository data) {
        this.data = data;
    }

    @Override
    public Notification save(Notification notification) {
        return data.save(NotificationRecord.fromDomain(notification)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Notification> findById(UUID id) {
        return data.findById(id).map(NotificationRecord::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsDuplicate(UUID recipientId, String eventType, String entityId) {
        return data.existsDuplicate(recipientId, eventType, entityId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Notification> search(UUID recipientId, boolean unreadOnly, Pageable pageable) {
        return data.search(recipientId, unreadOnly, pageable).map(NotificationRecord::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public long countUnread(UUID recipientId) {
        return data.countUnread(recipientId);
    }

    @Override
    public int markAllRead(UUID recipientId, Instant now) {
        return data.markAllRead(recipientId, now);
    }
}
