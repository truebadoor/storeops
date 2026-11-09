package ru.storeops.core.flow.infrastructure.persistence;

import java.util.Set;
import org.springframework.stereotype.Component;
import ru.storeops.core.flow.application.NotificationChannelPort;
import ru.storeops.core.flow.domain.Notification;
import ru.storeops.core.flow.domain.NotificationChannel;
import ru.storeops.core.flow.domain.NotificationPlan;
import ru.storeops.core.flow.domain.NotificationRepository;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * In-app канал: уведомление становится строкой notification (ящик пользователя),
 * доступной через GET /api/notifications.
 */
@Component
public class InAppChannelAdapter implements NotificationChannelPort {

    private final NotificationRepository notifications;
    private final ClockPort clock;

    public InAppChannelAdapter(NotificationRepository notifications, ClockPort clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    public Set<String> channels() {
        return Set.of(NotificationChannel.IN_APP.name());
    }

    @Override
    public void deliver(NotificationPlan plan) {
        notifications.save(Notification.create(
                plan.recipientId(), plan.eventType(), plan.title(), plan.body(),
                plan.entityType(), plan.entityId(), NotificationChannel.IN_APP, clock.now()));
    }
}
