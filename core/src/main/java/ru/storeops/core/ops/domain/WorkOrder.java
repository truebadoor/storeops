package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Наряд (единая сущность для инцидентов и ППР; различие через {@code origin}).
 * POJO-агрегат: инварианты и переходы — внутри, история статусов — коллекция агрегата,
 * доменные события накапливаются и публикуются application-слоем в той же транзакции.
 *
 * <p>Матрица переходов:
 * <ul>
 *   <li>NEW|REOPENED → ASSIGNED — assign (дедлайны SLA считаются приложением от now;
 *       флаги SLA-нарушений сбрасываются — новая попытка SLA)</li>
 *   <li>ASSIGNED → ACKNOWLEDGED — только назначенный TECHNICIAN</li>
 *   <li>ACKNOWLEDGED → EN_ROUTE — только назначенный TECHNICIAN</li>
 *   <li>EN_ROUTE|REOPENED → IN_PROGRESS — check-in (IN_PROGRESS — идемпотентный no-op)</li>
 *   <li>IN_PROGRESS → SUBMITTED — submit, только назначенный TECHNICIAN</li>
 *   <li>SUBMITTED → ACCEPTED (accept) | REOPENED (reject; перезапуск RESOLUTION-дедлайна,
 *       флаг resolutionBreached сбрасывается)</li>
 *   <li>ACCEPTED → CLOSED (+closed_at)</li>
 *   <li>NEW|ASSIGNED|ACKNOWLEDGED|EN_ROUTE|IN_PROGRESS → CANCELLED (+reason)</li>
 *   <li>ASSIGNED|ACKNOWLEDGED|EN_ROUTE|IN_PROGRESS → ASSIGNED — reassign (флаги
 *       SLA-нарушений сбрасываются — перезапуск SLA, ADR-8)</li>
 * </ul>
 */
public class WorkOrder extends AggregateRoot {

    public static final String AGGREGATE_TYPE = "work_order";

    private UUID id;
    private String number;
    private UUID networkId;
    private UUID storeId;
    private UUID equipmentId;
    private WorkOrderOrigin origin;
    private UUID incidentId;
    private UUID pmPlanId;
    private String title;
    private String description;
    private Priority priority;
    private UUID slaPolicyId;
    private WorkOrderStatus status;
    private UUID contractorId;
    private UUID technicianId;
    private Instant plannedWindowFrom;
    private Instant plannedWindowTo;
    private Instant reactionDeadline;
    private Instant arrivalDeadline;
    private Instant resolutionDeadline;
    private boolean reactionBreached;
    private boolean arrivalBreached;
    private boolean resolutionBreached;
    private String cancelReason;
    private UUID createdBy;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant acceptedAt;
    private Instant closedAt;
    private List<Map<String, Object>> checklistTemplate = List.of();
    private final List<StatusChange> history = new ArrayList<>();

    /** Создание наряда в статусе NEW (origin INCIDENT/PM); номер присваивает application-слой из sequence. */
    public static WorkOrder createNew(
            UUID id, String number, UUID networkId, UUID storeId, UUID equipmentId,
            WorkOrderOrigin origin, UUID incidentId, UUID pmPlanId,
            String title, String description, Priority priority, UUID slaPolicyId,
            UUID createdBy, List<Map<String, Object>> checklistTemplate, Instant now) {

        if (origin == WorkOrderOrigin.INCIDENT && incidentId == null) {
            throw new DomainRuleViolationException("Наряд с origin=INCIDENT требует ссылку на инцидент");
        }
        if (origin == WorkOrderOrigin.PM && pmPlanId == null) {
            throw new DomainRuleViolationException("Наряд с origin=PM требует ссылку на план ППР");
        }
        WorkOrder wo = new WorkOrder();
        wo.id = id;
        wo.number = number;
        wo.networkId = networkId;
        wo.storeId = storeId;
        wo.equipmentId = equipmentId;
        wo.origin = origin;
        wo.incidentId = incidentId;
        wo.pmPlanId = pmPlanId;
        wo.title = title;
        wo.description = description;
        wo.priority = priority;
        wo.slaPolicyId = slaPolicyId;
        wo.status = WorkOrderStatus.NEW;
        wo.createdBy = createdBy;
        wo.createdAt = now;
        wo.updatedAt = now;
        wo.checklistTemplate = checklistTemplate == null ? List.of() : List.copyOf(checklistTemplate);
        wo.history.add(new StatusChange(null, WorkOrderStatus.NEW, createdBy, null, now));
        wo.registerEvent(wo.event("wo.created", createdBy, wo.basePayload()));
        return wo;
    }

    /**
     * NEW|REOPENED → ASSIGNED. Дедлайны SLA задаёт application-слой (политика × now);
     * флаги SLA-нарушений сбрасываются — набор таймеров заменяется целиком (новая попытка SLA).
     */
    public void assign(UUID contractorId, UUID technicianId,
                       Instant plannedWindowFrom, Instant plannedWindowTo,
                       Instant reactionDeadline, Instant arrivalDeadline, Instant resolutionDeadline,
                       UUID actorUserId, String comment, Instant now) {
        if (status != WorkOrderStatus.NEW && status != WorkOrderStatus.REOPENED) {
            throw new DomainRuleViolationException(
                    "Назначение недоступно: наряд в статусе %s. Повторное назначение выполняется через reassign".formatted(status));
        }
        this.status = WorkOrderStatus.ASSIGNED;
        this.contractorId = contractorId;
        this.technicianId = technicianId;
        this.plannedWindowFrom = plannedWindowFrom;
        this.plannedWindowTo = plannedWindowTo;
        this.reactionDeadline = reactionDeadline;
        this.arrivalDeadline = arrivalDeadline;
        this.resolutionDeadline = resolutionDeadline;
        // таймеры SLA перезапускаются — флаги нарушений прошлой попытки сбрасываются (#287)
        this.reactionBreached = false;
        this.arrivalBreached = false;
        this.resolutionBreached = false;
        this.updatedAt = now;
        this.history.add(new StatusChange(previousStatus(), WorkOrderStatus.ASSIGNED, actorUserId, comment, now));
        registerEvent(event("wo.assigned", actorUserId, basePayload()));
    }

    /** ASSIGNED|ACKNOWLEDGED|EN_ROUTE|IN_PROGRESS → ASSIGNED (новый исполнитель); флаги SLA-нарушений сбрасываются (перезапуск SLA). */
    public void reassign(UUID contractorId, UUID technicianId,
                         Instant plannedWindowFrom, Instant plannedWindowTo,
                         Instant reactionDeadline, Instant arrivalDeadline, Instant resolutionDeadline,
                         UUID actorUserId, String comment, Instant now) {
        if (status != WorkOrderStatus.ASSIGNED && status != WorkOrderStatus.ACKNOWLEDGED
                && status != WorkOrderStatus.EN_ROUTE && status != WorkOrderStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException(
                    "Переназначение недоступно: наряд в статусе %s".formatted(status));
        }
        this.status = WorkOrderStatus.ASSIGNED;
        this.contractorId = contractorId;
        this.technicianId = technicianId;
        // плановое окно: пара задана целиком — перезапись; иначе прежнее окно сохраняется (#81)
        if (plannedWindowFrom != null && plannedWindowTo != null) {
            this.plannedWindowFrom = plannedWindowFrom;
            this.plannedWindowTo = plannedWindowTo;
        }
        this.reactionDeadline = reactionDeadline;
        this.arrivalDeadline = arrivalDeadline;
        this.resolutionDeadline = resolutionDeadline;
        // таймеры SLA перезапускаются — флаги нарушений прошлой попытки сбрасываются (#287)
        this.reactionBreached = false;
        this.arrivalBreached = false;
        this.resolutionBreached = false;
        this.updatedAt = now;
        this.history.add(new StatusChange(previousStatus(), WorkOrderStatus.ASSIGNED, actorUserId, comment, now));
        registerEvent(event("wo.reassigned", actorUserId, basePayload()));
    }

    /** ASSIGNED → ACKNOWLEDGED; только назначенный техник. */
    public void acknowledge(UUID actorUserId, Instant now) {
        requireAssignedTechnician(actorUserId, "Принять в работу может только назначенный техник");
        if (status != WorkOrderStatus.ASSIGNED) {
            throw new DomainRuleViolationException(
                    "Принятие в работу недоступно: наряд в статусе %s (ожидается ASSIGNED)".formatted(status));
        }
        this.status = WorkOrderStatus.ACKNOWLEDGED;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.ASSIGNED, WorkOrderStatus.ACKNOWLEDGED, actorUserId, null, now));
        registerEvent(event("wo.acknowledged", actorUserId, basePayload()));
    }

    /** ACKNOWLEDGED → EN_ROUTE; только назначенный техник. */
    public void enRoute(UUID actorUserId, Instant now) {
        requireAssignedTechnician(actorUserId, "Отметить выезд может только назначенный техник");
        if (status != WorkOrderStatus.ACKNOWLEDGED) {
            throw new DomainRuleViolationException(
                    "Выезд недоступен: наряд в статусе %s (ожидается ACKNOWLEDGED)".formatted(status));
        }
        this.status = WorkOrderStatus.EN_ROUTE;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.ACKNOWLEDGED, WorkOrderStatus.EN_ROUTE, actorUserId, null, now));
        registerEvent(event("wo.en_route", actorUserId, basePayload()));
    }

    /**
     * Check-in: EN_ROUTE|REOPENED → IN_PROGRESS; только назначенный техник.
     * Повторный check-in в IN_PROGRESS — идемпотентный no-op (второй визит см. fulfillment).
     */
    public void checkIn(UUID actorUserId, Instant now) {
        if (status == WorkOrderStatus.IN_PROGRESS) {
            return; // идемпотентность
        }
        requireAssignedTechnician(actorUserId, "Чек-ин может выполнить только назначенный техник");
        if (status != WorkOrderStatus.EN_ROUTE && status != WorkOrderStatus.REOPENED) {
            throw new DomainRuleViolationException(
                    "Чек-ин недоступен: наряд в статусе %s (ожидается EN_ROUTE)".formatted(status));
        }
        this.status = WorkOrderStatus.IN_PROGRESS;
        this.updatedAt = now;
        this.history.add(new StatusChange(previousStatus(), WorkOrderStatus.IN_PROGRESS, actorUserId, null, now));
        registerEvent(event("wo.checkin", actorUserId, basePayload()));
    }

    /** IN_PROGRESS → SUBMITTED; только назначенный техник. */
    public void submit(UUID actorUserId, String comment, Instant now) {
        requireAssignedTechnician(actorUserId, "Сдать работу может только назначенный техник");
        if (status != WorkOrderStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException(
                    "Сдача работы недоступна: наряд в статусе %s (ожидается IN_PROGRESS)".formatted(status));
        }
        this.status = WorkOrderStatus.SUBMITTED;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.IN_PROGRESS, WorkOrderStatus.SUBMITTED, actorUserId, comment, now));
        registerEvent(event("wo.submitted", actorUserId, basePayload()));
    }

    /** SUBMITTED → ACCEPTED (+accepted_at). Роль проверяет application-слой (директор магазина). */
    public void accept(UUID actorUserId, Instant now) {
        if (status != WorkOrderStatus.SUBMITTED) {
            throw new DomainRuleViolationException(
                    "Приёмка недоступна: наряд в статусе %s (ожидается SUBMITTED)".formatted(status));
        }
        this.status = WorkOrderStatus.ACCEPTED;
        this.acceptedAt = now;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.SUBMITTED, WorkOrderStatus.ACCEPTED, actorUserId, null, now));
        registerEvent(event("wo.accepted", actorUserId, basePayload()));
    }

    /** SUBMITTED → REOPENED; application-слой пересчитывает RESOLUTION-дедлайн (перезапуск SLA), resolutionBreached сбрасывается. */
    public void reject(UUID actorUserId, String reason, Instant newResolutionDeadline, Instant now) {
        if (status != WorkOrderStatus.SUBMITTED) {
            throw new DomainRuleViolationException(
                    "Отклонение недоступно: наряд в статусе %s (ожидается SUBMITTED)".formatted(status));
        }
        this.status = WorkOrderStatus.REOPENED;
        this.resolutionDeadline = newResolutionDeadline;
        // RESOLUTION-таймер перезапускается — флаг нарушения прошлой попытки сбрасывается (#287)
        this.resolutionBreached = false;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.SUBMITTED, WorkOrderStatus.REOPENED, actorUserId, reason, now));
        registerEvent(event("wo.rejected", actorUserId, rejectPayload(reason)));
    }

    /** ACCEPTED → CLOSED (+closed_at). */
    public void close(UUID actorUserId, String comment, Instant now) {
        if (status != WorkOrderStatus.ACCEPTED) {
            throw new DomainRuleViolationException(
                    "Закрытие недоступно: наряд в статусе %s (ожидается ACCEPTED)".formatted(status));
        }
        this.status = WorkOrderStatus.CLOSED;
        this.closedAt = now;
        this.updatedAt = now;
        this.history.add(new StatusChange(WorkOrderStatus.ACCEPTED, WorkOrderStatus.CLOSED, actorUserId, comment, now));
        registerEvent(event("wo.closed", actorUserId, basePayload()));
    }

    /** NEW|ASSIGNED|ACKNOWLEDGED|EN_ROUTE|IN_PROGRESS → CANCELLED (+reason). */
    public void cancel(UUID actorUserId, String reason, Instant now) {
        if (status != WorkOrderStatus.NEW && status != WorkOrderStatus.ASSIGNED
                && status != WorkOrderStatus.ACKNOWLEDGED && status != WorkOrderStatus.EN_ROUTE
                && status != WorkOrderStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException(
                    "Отмена недоступна: наряд в статусе %s".formatted(status));
        }
        if (reason == null || reason.isBlank()) {
            throw new DomainRuleViolationException("Отмена наряда требует причину");
        }
        this.status = WorkOrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.updatedAt = now;
        this.history.add(new StatusChange(previousStatus(), WorkOrderStatus.CANCELLED, actorUserId, reason, now));
        registerEvent(event("wo.cancelled", actorUserId, cancelPayload(reason)));
    }

    /** SLA-нарушение от flow-поллера; событие — только при первой установке флага (идемпотентно). */
    public void markSlaBreached(String timerKind, Instant now) {
        boolean changed = switch (timerKind) {
            case "REACTION" -> {
                if (reactionBreached) yield false;
                reactionBreached = true;
                yield true;
            }
            case "ARRIVAL" -> {
                if (arrivalBreached) yield false;
                arrivalBreached = true;
                yield true;
            }
            case "RESOLUTION" -> {
                if (resolutionBreached) yield false;
                resolutionBreached = true;
                yield true;
            }
            default -> throw new IllegalArgumentException("Неизвестный тип SLA-таймера: " + timerKind);
        };
        if (changed) {
            this.updatedAt = now;
            Map<String, Object> payload = basePayload();
            payload.put("timerKind", timerKind);
            registerEvent(event("wo.sla_breached", null, payload));
        }
    }

    /** SLA-эскалация от flow-поллера; уровень хранится в sla_timer (flow), сюда — только событие. */
    public void markSlaEscalated(String timerKind, int level, Instant now) {
        this.updatedAt = now;
        Map<String, Object> payload = basePayload();
        payload.put("timerKind", timerKind);
        payload.put("level", level);
        registerEvent(event("wo.sla_escalated", null, payload));
    }

    // ============================ инварианты ============================

    /** Плановое окно работ, задаваемое при генерации ППР (до первого assign). */
    public void assignPlannedWindow(Instant from, Instant to) {
        this.plannedWindowFrom = from;
        this.plannedWindowTo = to;
    }

    private void requireAssignedTechnician(UUID actorUserId, String message) {
        if (technicianId == null || actorUserId == null || !actorUserId.equals(technicianId)) {
            throw new AccessDeniedException(message);
        }
    }

    private WorkOrderStatus previousStatus() {
        return history.isEmpty() ? null : history.get(history.size() - 1).to();
    }

    private Map<String, Object> basePayload() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("woId", id.toString());
        payload.put("number", number);
        payload.put("origin", origin.name());
        payload.put("storeId", storeId.toString());
        payload.put("networkId", networkId.toString());
        payload.put("status", status.name());
        if (incidentId != null) {
            payload.put("incidentId", incidentId.toString());
        }
        if (pmPlanId != null) {
            payload.put("pmPlanId", pmPlanId.toString());
        }
        if (contractorId != null) {
            payload.put("contractorId", contractorId.toString());
        }
        if (technicianId != null) {
            payload.put("technicianId", technicianId.toString());
        }
        return payload;
    }

    private Map<String, Object> rejectPayload(String reason) {
        Map<String, Object> payload = basePayload();
        payload.put("reason", reason);
        return payload;
    }

    private Map<String, Object> cancelPayload(String reason) {
        Map<String, Object> payload = basePayload();
        payload.put("reason", reason);
        return payload;
    }

    private DomainEvent event(String type, UUID actorUserId, Map<String, Object> payload) {
        if (actorUserId != null) {
            payload.put("actorUserId", actorUserId.toString());
        }
        return new DomainEvent(UUID.randomUUID(), updatedAt != null ? updatedAt : createdAt,
                AGGREGATE_TYPE, id, type, payload);
    }


    // ============================ доступ ============================

    @Override
    public UUID id() {
        return id;
    }

    public String number() {
        return number;
    }

    public UUID networkId() {
        return networkId;
    }

    public UUID storeId() {
        return storeId;
    }

    public UUID equipmentId() {
        return equipmentId;
    }

    public WorkOrderOrigin origin() {
        return origin;
    }

    public UUID incidentId() {
        return incidentId;
    }

    public UUID pmPlanId() {
        return pmPlanId;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public Priority priority() {
        return priority;
    }

    public UUID slaPolicyId() {
        return slaPolicyId;
    }

    public WorkOrderStatus status() {
        return status;
    }

    public UUID contractorId() {
        return contractorId;
    }

    public UUID technicianId() {
        return technicianId;
    }

    public Instant plannedWindowFrom() {
        return plannedWindowFrom;
    }

    public Instant plannedWindowTo() {
        return plannedWindowTo;
    }

    public Instant reactionDeadline() {
        return reactionDeadline;
    }

    public Instant arrivalDeadline() {
        return arrivalDeadline;
    }

    public Instant resolutionDeadline() {
        return resolutionDeadline;
    }

    public boolean reactionBreached() {
        return reactionBreached;
    }

    public boolean arrivalBreached() {
        return arrivalBreached;
    }

    public boolean resolutionBreached() {
        return resolutionBreached;
    }

    public String cancelReason() {
        return cancelReason;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant acceptedAt() {
        return acceptedAt;
    }

    public Instant closedAt() {
        return closedAt;
    }

    public List<Map<String, Object>> checklistTemplate() {
        return checklistTemplate;
    }

    public List<StatusChange> history() {
        return List.copyOf(history);
    }

    int historySizeForPersistence() {
        return history.size();
    }

    /** Восстановление агрегата из БД (persistence-адаптер). */
    public static WorkOrder rehydrate(UUID id, String number, UUID networkId, UUID storeId, UUID equipmentId,
                                      WorkOrderOrigin origin, UUID incidentId, UUID pmPlanId,
                                      String title, String description, Priority priority, UUID slaPolicyId,
                                      WorkOrderStatus status, UUID contractorId, UUID technicianId,
                                      Instant plannedWindowFrom, Instant plannedWindowTo,
                                      Instant reactionDeadline, Instant arrivalDeadline, Instant resolutionDeadline,
                                      boolean reactionBreached, boolean arrivalBreached, boolean resolutionBreached,
                                      String cancelReason, UUID createdBy, Instant createdAt, Instant updatedAt,
                                      Instant acceptedAt, Instant closedAt,
                                      List<Map<String, Object>> checklistTemplate, List<StatusChange> history) {
        WorkOrder wo = new WorkOrder();
        wo.id = id;
        wo.number = number;
        wo.networkId = networkId;
        wo.storeId = storeId;
        wo.equipmentId = equipmentId;
        wo.origin = origin;
        wo.incidentId = incidentId;
        wo.pmPlanId = pmPlanId;
        wo.title = title;
        wo.description = description;
        wo.priority = priority;
        wo.slaPolicyId = slaPolicyId;
        wo.status = status;
        wo.contractorId = contractorId;
        wo.technicianId = technicianId;
        wo.plannedWindowFrom = plannedWindowFrom;
        wo.plannedWindowTo = plannedWindowTo;
        wo.reactionDeadline = reactionDeadline;
        wo.arrivalDeadline = arrivalDeadline;
        wo.resolutionDeadline = resolutionDeadline;
        wo.reactionBreached = reactionBreached;
        wo.arrivalBreached = arrivalBreached;
        wo.resolutionBreached = resolutionBreached;
        wo.cancelReason = cancelReason;
        wo.createdBy = createdBy;
        wo.createdAt = createdAt;
        wo.updatedAt = updatedAt;
        wo.acceptedAt = acceptedAt;
        wo.closedAt = closedAt;
        wo.checklistTemplate = checklistTemplate == null ? List.of() : List.copyOf(checklistTemplate);
        if (history != null) {
            wo.history.addAll(history);
        }
        return wo;
    }
}
