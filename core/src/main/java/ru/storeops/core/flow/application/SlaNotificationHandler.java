package ru.storeops.core.flow.application;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.storeops.core.flow.domain.NotificationPlan;
import ru.storeops.core.flow.domain.NotificationRule;
import ru.storeops.core.flow.domain.WorkOrderRef;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.NotFoundException;

/**
 * Consumer доменных событий нарядов → уведомления (матрица {@link NotificationRule}).
 * Данные наряда берутся из payload события (состояние на момент события); если в payload
 * не хватает полей — из snapshot наряда. Наряд, удалённый к моменту доставки, не блокирует
 * обработку (событие помечается обработанным без уведомлений).
 */
@Component
public class SlaNotificationHandler implements DomainEventHandler {

    private static final Logger log = LoggerFactory.getLogger(SlaNotificationHandler.class);

    private final NotificationRule rule;
    private final NotificationService notificationService;
    private final Optional<WorkOrderPort> workOrderPort;

    public SlaNotificationHandler(UserLookupPort userLookupPort,
                                  NotificationService notificationService,
                                  org.springframework.beans.factory.ObjectProvider<WorkOrderPort> workOrderPort) {
        this.rule = new NotificationRule(userLookupPort);
        this.notificationService = notificationService;
        this.workOrderPort = Optional.ofNullable(workOrderPort.getIfAvailable());
    }

    @Override
    public Set<String> supportedEventTypes() {
        return Set.of(NotificationRule.EVT_ASSIGNED, NotificationRule.EVT_SLA_BREACHED,
                NotificationRule.EVT_REJECTED, NotificationRule.EVT_ACCEPTED, NotificationRule.EVT_CLOSED);
    }

    @Override
    public void handle(DomainEvent event) {
        WorkOrderRef ref = resolveRef(event);
        if (ref == null) {
            log.warn("Событие {} {}: наряд недоступен, уведомления не созданы",
                    event.type(), event.aggregateId());
            return;
        }
        List<NotificationPlan> plans = rule.plansFor(event.type(), ref);
        int created = notificationService.dispatch(plans);
        if (created > 0) {
            log.debug("Событие {} {}: создано уведомлений {}", event.type(), event.aggregateId(), created);
        }
    }

    // ============================ ref из payload/snapshot ============================

    private WorkOrderRef resolveRef(DomainEvent event) {
        Map<String, Object> payload = event.payload() == null ? Map.of() : event.payload();
        UUID workOrderId = event.aggregateId();
        UUID networkId = uuid(payload.get("networkId"));
        UUID storeId = uuid(payload.get("storeId"));
        UUID contractorId = uuid(payload.get("contractorId"));
        UUID technicianId = uuid(payload.get("technicianId"));
        String number = str(payload.get("number"));
        if (networkId == null || storeId == null) {
            // payload неполон (нестандартное событие) — достраиваем из snapshot наряда
            WorkOrderSnapshot snapshot = snapshot(workOrderId);
            if (snapshot == null) {
                return null;
            }
            return new WorkOrderRef(workOrderId,
                    number != null ? number : snapshot.number(),
                    networkId != null ? networkId : snapshot.networkId(),
                    storeId != null ? storeId : snapshot.storeId(),
                    contractorId != null ? contractorId : snapshot.contractorId(),
                    technicianId != null ? technicianId : snapshot.technicianId(),
                    str(payload.get("timerKind")));
        }
        return new WorkOrderRef(workOrderId, number, networkId, storeId, contractorId, technicianId,
                str(payload.get("timerKind")));
    }

    private WorkOrderSnapshot snapshot(UUID workOrderId) {
        WorkOrderPort port = workOrderPort.orElse(null);
        if (port == null) {
            return null;
        }
        try {
            return port.snapshot(workOrderId);
        } catch (NotFoundException ex) {
            return null;
        }
    }

    private UUID uuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String str(Object value) {
        return value == null ? null : value.toString();
    }
}
