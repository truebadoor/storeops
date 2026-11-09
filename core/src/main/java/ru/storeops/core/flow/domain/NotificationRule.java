package ru.storeops.core.flow.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.identity.application.port.UserLookupPort;

/**
 * Матрица правил уведомлений по доменным событиям нарядов (чистая доменная политика,
 * резолв получателей — через порт identity). Неизвестные типы событий получателей не дают.
 *
 * <pre>
 * wo.assigned     → TECHNICIAN наряда + CONTRACTOR_MANAGER его подрядчика
 * wo.sla_breached → DISPATCHER сети + OPERATIONS_HEAD (все сети)
 * wo.rejected     → CONTRACTOR_MANAGER + DISPATCHER сети
 * wo.accepted     → TECHNICIAN
 * wo.closed       → STORE_DIRECTOR магазина наряда
 * </pre>
 */
public class NotificationRule {

    public static final String EVT_ASSIGNED = "wo.assigned";
    public static final String EVT_SLA_BREACHED = "wo.sla_breached";
    public static final String EVT_REJECTED = "wo.rejected";
    public static final String EVT_ACCEPTED = "wo.accepted";
    public static final String EVT_CLOSED = "wo.closed";

    private final UserLookupPort users;

    public NotificationRule(UserLookupPort users) {
        this.users = users;
    }

    /** Получатели и тексты уведомлений по событию; пустой список — правило не задано. */
    public List<NotificationPlan> plansFor(String eventType, WorkOrderRef wo) {
        if (wo == null || wo.workOrderId() == null) {
            return List.of();
        }
        return switch (eventType == null ? "" : eventType) {
            case EVT_ASSIGNED -> plans(wo, EVT_ASSIGNED, "Назначен наряд",
                    "Наряд %s назначен в работу.".formatted(wo.number()),
                    technician(wo), contractorManagers(wo.contractorId()));
            case EVT_SLA_BREACHED -> {
                TimerKind kind = TimerKind.ofOrNull(wo.timerKind());
                String kindRu = kind == null ? "SLA" : kind.ruName();
                yield plans(wo, EVT_SLA_BREACHED, "Нарушение SLA",
                        "По наряду %s нарушен SLA (%s).".formatted(wo.number(), kindRu),
                        dispatchers(wo.networkId()), operationsHeads());
            }
            case EVT_REJECTED -> plans(wo, EVT_REJECTED, "Наряд отклонён",
                    "Наряд %s отклонён заказчиком, SLA устранения перезапущен.".formatted(wo.number()),
                    contractorManagers(wo.contractorId()), dispatchers(wo.networkId()));
            case EVT_ACCEPTED -> plans(wo, EVT_ACCEPTED, "Наряд принят",
                    "Наряд %s принят заказчиком.".formatted(wo.number()),
                    technician(wo), List.of());
            case EVT_CLOSED -> plans(wo, EVT_CLOSED, "Наряд закрыт",
                    "Наряд %s закрыт.".formatted(wo.number()),
                    storeDirectors(wo.networkId(), wo.storeId()), List.of());
            default -> List.of();
        };
    }

    // ============================ резолв получателей ============================

    /** Техник наряда (по id, только активный). */
    private List<UUID> technician(WorkOrderRef wo) {
        if (wo.technicianId() == null) {
            return List.of();
        }
        return users.findById(wo.technicianId())
                .filter(UserSnapshot::isActive)
                .map(u -> List.of(u.id()))
                .orElse(List.of());
    }

    /** Менеджеры подрядчика наряда (активные). */
    private List<UUID> contractorManagers(UUID contractorId) {
        if (contractorId == null) {
            return List.of();
        }
        return users.findActiveByRoleAndContractor("CONTRACTOR_MANAGER", contractorId)
                .stream().map(UserSnapshot::id).toList();
    }

    /** Диспетчеры сети наряда (активные). */
    private List<UUID> dispatchers(UUID networkId) {
        if (networkId == null) {
            return List.of();
        }
        return users.findActiveByRoleAndNetwork("DISPATCHER", networkId)
                .stream().map(UserSnapshot::id).toList();
    }

    /** Руководители эксплуатации — все сети. */
    private List<UUID> operationsHeads() {
        return users.findActiveByRoleAndNetwork("OPERATIONS_HEAD", null)
                .stream().map(UserSnapshot::id).toList();
    }

    /** Директора конкретного магазина сети (фильтр по storeId поверх выборки по сети). */
    private List<UUID> storeDirectors(UUID networkId, UUID storeId) {
        if (networkId == null || storeId == null) {
            return List.of();
        }
        return users.findActiveByRoleAndNetwork("STORE_DIRECTOR", networkId)
                .stream()
                .filter(u -> storeId.equals(u.storeId()))
                .map(UserSnapshot::id)
                .toList();
    }

    // ============================ сборка планов ============================

    private List<NotificationPlan> plans(WorkOrderRef wo, String eventType, String title, String body,
                                         List<UUID> first, List<UUID> second) {
        String entityId = entityIdOf(wo);
        Map<UUID, NotificationPlan> byRecipient = new LinkedHashMap<>();
        for (UUID recipient : first) {
            byRecipient.putIfAbsent(recipient, plan(recipient, eventType, title, body, entityId));
        }
        for (UUID recipient : second) {
            byRecipient.putIfAbsent(recipient, plan(recipient, eventType, title, body, entityId));
        }
        return new ArrayList<>(byRecipient.values());
    }

    /**
     * Идентичность факта для дедупликации: id наряда; для SLA-событий — «наряд.типТаймера»
     * (нарушение REACTION и RESOLUTION — разные факты, оба должны быть доставлены).
     */
    private String entityIdOf(WorkOrderRef wo) {
        if (wo.timerKind() == null) {
            return wo.workOrderId().toString();
        }
        return wo.workOrderId() + "." + wo.timerKind();
    }

    private NotificationPlan plan(UUID recipientId, String eventType, String title, String body, String entityId) {
        return new NotificationPlan(recipientId, eventType, title, body,
                WorkOrderRef.ENTITY_TYPE, entityId, NotificationChannel.IN_APP);
    }
}
