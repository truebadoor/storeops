package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * План планово-предупредительных работ. Генерация нарядов (origin=PM) — оркестрация
 * application-слоя: копия checklist_template попадает в work_order.checklist_template.
 */
public class PmPlan {

    private UUID id;
    private UUID networkId;
    private String name;
    private PmPlanKind kind;
    private String equipmentKind;
    private String description;
    private int durationHours;
    private UUID slaPolicyId;
    private List<Map<String, Object>> checklistTemplate;
    private boolean isActive;
    private Instant nextDueAt;
    private UUID createdBy;
    private Instant createdAt;
    private Instant updatedAt;

    public static PmPlan create(UUID id, UUID networkId, String name, PmPlanKind kind, String equipmentKind,
                                String description, int durationHours, UUID slaPolicyId,
                                List<Map<String, Object>> checklistTemplate, Instant nextDueAt,
                                UUID createdBy, Instant now) {
        if (durationHours <= 0) {
            throw new DomainRuleViolationException("Длительность ППР должна быть положительной");
        }
        PmPlan plan = new PmPlan();
        plan.id = id;
        plan.networkId = networkId;
        plan.name = name;
        plan.kind = kind;
        plan.equipmentKind = equipmentKind;
        plan.description = description;
        plan.durationHours = durationHours;
        plan.slaPolicyId = slaPolicyId;
        plan.checklistTemplate = checklistTemplate == null ? List.of() : List.copyOf(checklistTemplate);
        plan.isActive = true;
        plan.nextDueAt = nextDueAt;
        plan.createdBy = createdBy;
        plan.createdAt = now;
        plan.updatedAt = now;
        return plan;
    }

    /** Полное обновление полей плана (PATCH). */
    public void update(String name, PmPlanKind kind, String equipmentKind, String description,
                       int durationHours, UUID slaPolicyId, List<Map<String, Object>> checklistTemplate,
                       Instant nextDueAt, Instant now) {
        if (durationHours <= 0) {
            throw new DomainRuleViolationException("Длительность ППР должна быть положительной");
        }
        this.name = name;
        this.kind = kind;
        this.equipmentKind = equipmentKind;
        this.description = description;
        this.durationHours = durationHours;
        this.slaPolicyId = slaPolicyId;
        this.checklistTemplate = checklistTemplate == null ? List.of() : List.copyOf(checklistTemplate);
        this.nextDueAt = nextDueAt;
        this.updatedAt = now;
    }

    /** Деактивация плана (archive). */
    public void archive(Instant now) {
        this.isActive = false;
        this.updatedAt = now;
    }

    /** Сдвиг окна следующей генерации по виду периодичности (после generateDue). */
    public void advanceNextDueAt(Instant now) {
        this.nextDueAt = switch (kind) {
            case MONTHLY -> now.plus(java.time.Duration.ofDays(30));
            case QUARTERLY -> now.plus(java.time.Duration.ofDays(91));
            case SEMI_ANNUAL -> now.plus(java.time.Duration.ofDays(182));
            case ANNUAL -> now.plus(java.time.Duration.ofDays(365));
            case CUSTOM -> now.plus(java.time.Duration.ofDays(30));
        };
        this.updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public UUID networkId() {
        return networkId;
    }

    public String name() {
        return name;
    }

    public PmPlanKind kind() {
        return kind;
    }

    public String equipmentKind() {
        return equipmentKind;
    }

    public String description() {
        return description;
    }

    public int durationHours() {
        return durationHours;
    }

    public UUID slaPolicyId() {
        return slaPolicyId;
    }

    public List<Map<String, Object>> checklistTemplate() {
        return checklistTemplate;
    }

    public boolean isActive() {
        return isActive;
    }

    public Instant nextDueAt() {
        return nextDueAt;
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

    /** Восстановление агрегата из БД (persistence-адаптер). */
    public static PmPlan rehydrate(UUID id, UUID networkId, String name, PmPlanKind kind, String equipmentKind,
                                   String description, int durationHours, UUID slaPolicyId,
                                   List<Map<String, Object>> checklistTemplate, boolean isActive,
                                   Instant nextDueAt, UUID createdBy, Instant createdAt, Instant updatedAt) {
        PmPlan plan = new PmPlan();
        plan.id = id;
        plan.networkId = networkId;
        plan.name = name;
        plan.kind = kind;
        plan.equipmentKind = equipmentKind;
        plan.description = description;
        plan.durationHours = durationHours;
        plan.slaPolicyId = slaPolicyId;
        plan.checklistTemplate = checklistTemplate == null ? List.of() : List.copyOf(checklistTemplate);
        plan.isActive = isActive;
        plan.nextDueAt = nextDueAt;
        plan.createdBy = createdBy;
        plan.createdAt = createdAt;
        plan.updatedAt = updatedAt;
        return plan;
    }
}
