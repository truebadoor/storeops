package ru.storeops.core.flow.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Уведомление пользователя (строка in-app ящика). Создаётся InApp-каналом при
 * обработке доменных событий; дедупликация — {@code NotificationRepository#existsDuplicate}.
 */
public class Notification {

    private final UUID id;
    private final UUID recipientId;
    private final String eventType;
    private final String title;
    private final String body;
    private final String entityType;
    private final String entityId;
    private final NotificationChannel channel;
    private Instant readAt;
    private final Instant createdAt;

    private Notification(UUID id, UUID recipientId, String eventType, String title, String body,
                         String entityType, String entityId, NotificationChannel channel,
                         Instant readAt, Instant createdAt) {
        if (recipientId == null) {
            throw new IllegalArgumentException("Уведомление требует получателя");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("Уведомление требует тип события");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Уведомление требует заголовок");
        }
        this.id = id == null ? UUID.randomUUID() : id;
        this.recipientId = recipientId;
        this.eventType = eventType;
        this.title = title;
        this.body = body;
        this.entityType = entityType;
        this.entityId = entityId;
        this.channel = channel == null ? NotificationChannel.IN_APP : channel;
        this.readAt = readAt;
        this.createdAt = createdAt == null ? Instant.now() : createdAt;
    }

    /** Новое непрочитанное уведомление. */
    public static Notification create(UUID recipientId, String eventType, String title, String body,
                                      String entityType, String entityId, NotificationChannel channel, Instant now) {
        return new Notification(UUID.randomUUID(), recipientId, eventType, title, body,
                entityType, entityId, channel, null, now);
    }

    /** Восстановление из БД (адаптер persistence). */
    public static Notification restore(UUID id, UUID recipientId, String eventType, String title, String body,
                                       String entityType, String entityId, NotificationChannel channel,
                                       Instant readAt, Instant createdAt) {
        return new Notification(id, recipientId, eventType, title, body, entityType, entityId, channel, readAt, createdAt);
    }

    /** Отметка прочтения; повторная — no-op (идемпотентно). */
    public void markRead(Instant now) {
        if (readAt == null) {
            this.readAt = now;
        }
    }

    public boolean isUnread() {
        return readAt == null;
    }

    public UUID id() {
        return id;
    }

    public UUID recipientId() {
        return recipientId;
    }

    public String eventType() {
        return eventType;
    }

    public String title() {
        return title;
    }

    public String body() {
        return body;
    }

    public String entityType() {
        return entityType;
    }

    public String entityId() {
        return entityId;
    }

    public NotificationChannel channel() {
        return channel;
    }

    public Instant readAt() {
        return readAt;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
