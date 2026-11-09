package ru.storeops.core.ops.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA-модель pm_plan (схема V1). */
@Entity
@Table(name = "pm_plan")
public class PmPlanEntity {

    @Id
    private UUID id;

    @Column(name = "network_id", nullable = false)
    private UUID networkId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "equipment_kind")
    private String equipmentKind;

    @Column(name = "description")
    private String description;

    @Column(name = "duration_hours", nullable = false)
    private int durationHours;

    @Column(name = "sla_policy_id")
    private UUID slaPolicyId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "checklist_template", columnDefinition = "jsonb")
    private List<Map<String, Object>> checklistTemplate;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "next_due_at")
    private Instant nextDueAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PmPlanEntity() {
    }

    /** Заполнение всех полей из домена (persistence-адаптер). */
    void apply(UUID id, UUID networkId, String name, String kind, String equipmentKind, String description,
               int durationHours, UUID slaPolicyId, List<Map<String, Object>> checklistTemplate,
               boolean isActive, Instant nextDueAt, UUID createdBy, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.networkId = networkId;
        this.name = name;
        this.kind = kind;
        this.equipmentKind = equipmentKind;
        this.description = description;
        this.durationHours = durationHours;
        this.slaPolicyId = slaPolicyId;
        this.checklistTemplate = checklistTemplate;
        this.isActive = isActive;
        this.nextDueAt = nextDueAt;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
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

    public String kind() {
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
}
