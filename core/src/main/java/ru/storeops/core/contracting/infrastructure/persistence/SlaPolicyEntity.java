package ru.storeops.core.contracting.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** JPA-модель таблицы sla_policy (V1__init.sql). */
@Entity
@Table(name = "sla_policy")
public class SlaPolicyEntity {

    @Id
    private UUID id;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "priority", nullable = false, length = 16)
    private String priority;

    @Column(name = "reaction_minutes", nullable = false)
    private int reactionMinutes;

    @Column(name = "arrival_minutes", nullable = false)
    private int arrivalMinutes;

    @Column(name = "resolution_minutes", nullable = false)
    private int resolutionMinutes;

    /** null = круглосуточно (пилот). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "working_hours", columnDefinition = "jsonb")
    private Map<String, Object> workingHours;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SlaPolicyEntity() {
    }

    public SlaPolicyEntity(UUID id, String code, String name, String priority, int reactionMinutes,
                           int arrivalMinutes, int resolutionMinutes, Map<String, Object> workingHours,
                           String status, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.priority = priority;
        this.reactionMinutes = reactionMinutes;
        this.arrivalMinutes = arrivalMinutes;
        this.resolutionMinutes = resolutionMinutes;
        this.workingHours = workingHours;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() {
        return id;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String priority() {
        return priority;
    }

    public int reactionMinutes() {
        return reactionMinutes;
    }

    public int arrivalMinutes() {
        return arrivalMinutes;
    }

    public int resolutionMinutes() {
        return resolutionMinutes;
    }

    public Map<String, Object> workingHours() {
        return workingHours;
    }

    public String status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public void update(String code, String name, String priority, int reactionMinutes, int arrivalMinutes,
                       int resolutionMinutes, Map<String, Object> workingHours, String status,
                       Instant updatedAt) {
        this.code = code;
        this.name = name;
        this.priority = priority;
        this.reactionMinutes = reactionMinutes;
        this.arrivalMinutes = arrivalMinutes;
        this.resolutionMinutes = resolutionMinutes;
        this.workingHours = workingHours;
        this.status = status;
        this.updatedAt = updatedAt;
    }
}
