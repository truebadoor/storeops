package ru.storeops.core.flow.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.flow.domain.Notification;
import ru.storeops.core.flow.domain.NotificationChannel;

/** JPA-модель notification (in-app ящик пользователя). */
@Entity
@Table(name = "notification")
public class NotificationRecord {

    @Id
    private UUID id;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "body")
    private String body;

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @Column(name = "channel", nullable = false)
    private String channel;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NotificationRecord() {
    }

    public static NotificationRecord fromDomain(Notification notification) {
        NotificationRecord record = new NotificationRecord();
        record.id = notification.id();
        record.recipientId = notification.recipientId();
        record.eventType = notification.eventType();
        record.title = notification.title();
        record.body = notification.body();
        record.entityType = notification.entityType();
        record.entityId = notification.entityId();
        record.channel = notification.channel().name();
        record.readAt = notification.readAt();
        record.createdAt = notification.createdAt();
        return record;
    }

    public Notification toDomain() {
        return Notification.restore(id, recipientId, eventType, title, body, entityType, entityId,
                NotificationChannel.valueOf(channel), readAt, createdAt);
    }
}
