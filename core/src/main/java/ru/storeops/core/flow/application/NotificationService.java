package ru.storeops.core.flow.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.domain.Notification;
import ru.storeops.core.flow.domain.NotificationPlan;
import ru.storeops.core.flow.domain.NotificationRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.NotFoundException;

/**
 * Use cases уведомлений: доставка планов правил (с дедупликацией), чтение своего ящика.
 * Чтение/разметка — только свои уведомления (чужое → 403).
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final Map<String, NotificationChannelPort> channelsByCode;
    private final Set<String> activeChannels;
    private final ClockPort clock;
    private final CurrentUserPort currentUserPort;

    public NotificationService(NotificationRepository notifications,
                               List<NotificationChannelPort> channelAdapters,
                               @Value("${storeops.notifications.channels:IN_APP}") String activeChannelsCsv,
                               ClockPort clock,
                               CurrentUserPort currentUserPort) {
        this.notifications = notifications;
        this.channelsByCode = channelAdapters.stream()
                .flatMap(adapter -> adapter.channels().stream().map(code -> Map.entry(code, adapter)))
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        this.activeChannels = java.util.Arrays.stream(activeChannelsCsv.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.clock = clock;
        this.currentUserPort = currentUserPort;
    }

    /**
     * Доставить планы уведомлений во все активные каналы. Дедупликация: план с той же
     * тройкой (получатель, тип события, сущность) не доставляется повторно.
     *
     * @return количество реально созданных уведомлений
     */
    @Transactional
    public int dispatch(List<NotificationPlan> plans) {
        if (plans == null || plans.isEmpty()) {
            return 0;
        }
        int created = 0;
        for (NotificationPlan plan : plans) {
            if (notifications.existsDuplicate(plan.recipientId(), plan.eventType(), plan.entityId())) {
                continue;
            }
            for (String code : activeChannels) {
                NotificationChannelPort channel = channelsByCode.get(code);
                if (channel != null) {
                    channel.deliver(plan);
                    created++;
                }
            }
        }
        return created;
    }

    /** Свои уведомления, новые сверху; unreadOnly — только непрочитанные. */
    @Transactional(readOnly = true)
    public Page<Notification> myNotifications(boolean unreadOnly, PageRequest request) {
        UUID userId = currentUserPort.require().userId();
        return notifications.search(userId, unreadOnly, request.toPageable());
    }

    /** Количество непрочитанных своих уведомлений. */
    @Transactional(readOnly = true)
    public long myUnreadCount() {
        UUID userId = currentUserPort.require().userId();
        return notifications.countUnread(userId);
    }

    /** Отметить своё уведомление прочитанным; чужое → 403, отсутствующее → 404. */
    @Transactional
    public void markRead(UUID notificationId) {
        UUID userId = currentUserPort.require().userId();
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> NotFoundException.of("Уведомление", notificationId));
        if (!notification.recipientId().equals(userId)) {
            throw new AccessDeniedException("Отмечать прочитанным можно только свои уведомления");
        }
        notification.markRead(clock.now());
        notifications.save(notification);
    }

    /** Отметить все свои непрочитанные; возвращает количество. */
    @Transactional
    public int markAllRead() {
        UUID userId = currentUserPort.require().userId();
        return notifications.markAllRead(userId, clock.now());
    }
}
