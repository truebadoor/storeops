package ru.storeops.core.flow.infrastructure.web.dto;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.flow.domain.Notification;

/** Элемент ящика уведомлений (GET /api/notifications). */
public record NotificationView(
        UUID id,
        String eventType,
        String title,
        String body,
        String entityType,
        String entityId,
        String channel,
        Instant readAt,
        Instant createdAt) {

    public static NotificationView from(Notification notification) {
        return new NotificationView(
                notification.id(),
                notification.eventType(),
                notification.title(),
                notification.body(),
                notification.entityType(),
                notification.entityId(),
                notification.channel().name(),
                notification.readAt(),
                notification.createdAt());
    }
}
