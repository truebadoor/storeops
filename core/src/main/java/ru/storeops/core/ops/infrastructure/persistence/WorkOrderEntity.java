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

/** JPA-модель work_order (схема V1 + V120: checklist_template jsonb). */
@Entity
@Table(name = "work_order")
public class WorkOrderEntity {

    @Id
    private UUID id;

    @Column(name = "number", nullable = false)
    private String number;

    @Column(name = "network_id", nullable = false)
    private UUID networkId;

    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    @Column(name = "equipment_id")
    private UUID equipmentId;

    @Column(name = "origin", nullable = false)
    private String origin;

    @Column(name = "incident_id", unique = true)
    private UUID incidentId;

    @Column(name = "pm_plan_id")
    private UUID pmPlanId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "priority", nullable = false)
    private String priority;

    @Column(name = "sla_policy_id")
    private UUID slaPolicyId;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "contractor_id")
    private UUID contractorId;

    @Column(name = "technician_id")
    private UUID technicianId;

    @Column(name = "planned_window_from")
    private Instant plannedWindowFrom;

    @Column(name = "planned_window_to")
    private Instant plannedWindowTo;

    @Column(name = "reaction_deadline")
    private Instant reactionDeadline;

    @Column(name = "arrival_deadline")
    private Instant arrivalDeadline;

    @Column(name = "resolution_deadline")
    private Instant resolutionDeadline;

    @Column(name = "reaction_breached", nullable = false)
    private boolean reactionBreached;

    @Column(name = "arrival_breached", nullable = false)
    private boolean arrivalBreached;

    @Column(name = "resolution_breached", nullable = false)
    private boolean resolutionBreached;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "checklist_template", columnDefinition = "jsonb")
    private List<Map<String, Object>> checklistTemplate;

    protected WorkOrderEntity() {
    }

    /** Заполнение всех полей из домена (persistence-адаптер). */
    void apply(UUID id, String number, UUID networkId, UUID storeId, UUID equipmentId,
               String origin, UUID incidentId, UUID pmPlanId, String title, String description,
               String priority, UUID slaPolicyId, String status, UUID contractorId, UUID technicianId,
               Instant plannedWindowFrom, Instant plannedWindowTo, Instant reactionDeadline,
               Instant arrivalDeadline, Instant resolutionDeadline, boolean reactionBreached,
               boolean arrivalBreached, boolean resolutionBreached, String cancelReason, UUID createdBy,
               Instant createdAt, Instant updatedAt, Instant acceptedAt, Instant closedAt,
               List<Map<String, Object>> checklistTemplate) {
        this.id = id;
        this.number = number;
        this.networkId = networkId;
        this.storeId = storeId;
        this.equipmentId = equipmentId;
        this.origin = origin;
        this.incidentId = incidentId;
        this.pmPlanId = pmPlanId;
        this.title = title;
        this.description = description;
        this.priority = priority;
        this.slaPolicyId = slaPolicyId;
        this.status = status;
        this.contractorId = contractorId;
        this.technicianId = technicianId;
        this.plannedWindowFrom = plannedWindowFrom;
        this.plannedWindowTo = plannedWindowTo;
        this.reactionDeadline = reactionDeadline;
        this.arrivalDeadline = arrivalDeadline;
        this.resolutionDeadline = resolutionDeadline;
        this.reactionBreached = reactionBreached;
        this.arrivalBreached = arrivalBreached;
        this.resolutionBreached = resolutionBreached;
        this.cancelReason = cancelReason;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.acceptedAt = acceptedAt;
        this.closedAt = closedAt;
        this.checklistTemplate = checklistTemplate;
    }

    // ============================ доступ ============================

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

    public String origin() {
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

    public String priority() {
        return priority;
    }

    public UUID slaPolicyId() {
        return slaPolicyId;
    }

    public String status() {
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
}
