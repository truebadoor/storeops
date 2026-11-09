package ru.storeops.core.flow.application;

import java.util.Set;
import ru.storeops.core.flow.domain.NotificationPlan;

/**
 * Driven-порт канала доставки уведомлений. Реализации: InAppChannelAdapter (строка
 * notification), LoggingChannelAdapter (EMAIL/SMS — в пилоте только лог).
 * Активные каналы задаются конфигом {@code storeops.notifications.channels}.
 */
public interface NotificationChannelPort {

    /** Коды каналов, которые обслуживает адаптер (IN_APP, EMAIL, SMS). */
    Set<String> channels();

    /** Доставить одно уведомление получателю. */
    void deliver(NotificationPlan plan);
}
