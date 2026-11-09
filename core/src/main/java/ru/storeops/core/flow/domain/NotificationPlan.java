package ru.storeops.core.flow.domain;

import java.util.UUID;

/**
 * Готовое к доставке уведомление для одного получателя: результат применения
 * {@link NotificationRule} к доменному событию. Каналы доставки (IN_APP/EMAIL/SMS)
 * выбирает {@code NotificationService} из конфигурации.
 *
 * @param entityId идентичность факта для дедупликации: id наряда, для SLA-событий —
 *                 «наряд.типТаймера» (нарушение REACTION и RESOLUTION — разные факты)
 */
public record NotificationPlan(
        UUID recipientId,
        String eventType,
        String title,
        String body,
        String entityType,
        String entityId,
        NotificationChannel channel) {
}
