package ru.storeops.core.flow.infrastructure.persistence;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.storeops.core.flow.application.NotificationChannelPort;
import ru.storeops.core.flow.domain.NotificationPlan;

/**
 * EMAIL/SMS каналы пилота — без интеграций: доставка фиксируется в логе.
 * Активны только если перечислены в storeops.notifications.channels (по умолчанию IN_APP).
 */
@Component
public class LoggingChannelAdapter implements NotificationChannelPort {

    private static final Logger log = LoggerFactory.getLogger(LoggingChannelAdapter.class);

    @Override
    public Set<String> channels() {
        return Set.of("EMAIL", "SMS");
    }

    @Override
    public void deliver(NotificationPlan plan) {
        log.info("Уведомление {} получателю {}: {} — {}",
                plan.eventType(), plan.recipientId(), plan.title(), plan.body());
    }
}
