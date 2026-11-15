package ru.storeops.core.contracting.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * SLA-политика: нормативы реакции/прибытия/решения по приоритету.
 * Инвариант: все три норматива строго больше нуля.
 */
public class SlaPolicy extends AggregateRoot {

    private final UUID id;
    private String code;
    private String name;
    private Priority priority;
    private long reactionMinutes;
    private long arrivalMinutes;
    private long resolutionMinutes;
    private Map<String, Object> workingHours;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private SlaPolicy(UUID id, String code, String name, Priority priority, long reactionMinutes,
                      long arrivalMinutes, long resolutionMinutes, Map<String, Object> workingHours,
                      EntityStatus status, Instant createdAt, Instant updatedAt) {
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

    public static SlaPolicy create(UUID id, String code, String name, Priority priority,
                                   long reactionMinutes, long arrivalMinutes, long resolutionMinutes,
                                   Map<String, Object> workingHours, Instant now) {
        validate(code, name, priority, reactionMinutes, arrivalMinutes, resolutionMinutes);
        return new SlaPolicy(id, code.trim(), name.trim(), priority,
                reactionMinutes, arrivalMinutes, resolutionMinutes, workingHours,
                EntityStatus.ACTIVE, now, now);
    }

    public static SlaPolicy rehydrate(UUID id, String code, String name, Priority priority,
                                      long reactionMinutes, long arrivalMinutes, long resolutionMinutes,
                                      Map<String, Object> workingHours, EntityStatus status,
                                      Instant createdAt, Instant updatedAt) {
        return new SlaPolicy(id, code, name, priority, reactionMinutes, arrivalMinutes,
                resolutionMinutes, workingHours, status, createdAt, updatedAt);
    }

    public void update(String newCode, String newName, Priority newPriority, long newReactionMinutes,
                       long newArrivalMinutes, long newResolutionMinutes,
                       Map<String, Object> newWorkingHours, Instant now) {
        validate(newCode, newName, newPriority, newReactionMinutes, newArrivalMinutes, newResolutionMinutes);
        this.code = newCode.trim();
        this.name = newName.trim();
        this.priority = newPriority;
        this.reactionMinutes = newReactionMinutes;
        this.arrivalMinutes = newArrivalMinutes;
        this.resolutionMinutes = newResolutionMinutes;
        this.workingHours = newWorkingHours;
        this.updatedAt = now;
    }

    /** Идемпотентна: повторная архивация не меняет состояние (включая updatedAt). */
    public void archive(Instant now) {
        if (this.status == EntityStatus.ARCHIVED) {
            return;
        }
        this.status = EntityStatus.ARCHIVED;
        this.updatedAt = now;
    }

    private static void validate(String code, String name, Priority priority,
                                 long reactionMinutes, long arrivalMinutes, long resolutionMinutes) {
        if (code == null || code.isBlank()) {
            throw new DomainRuleViolationException("Код SLA-политики обязателен");
        }
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название SLA-политики обязательно");
        }
        if (priority == null) {
            throw new DomainRuleViolationException("Приоритет SLA-политики обязателен");
        }
        if (reactionMinutes <= 0) {
            throw new DomainRuleViolationException("reaction_minutes должен быть больше нуля");
        }
        if (arrivalMinutes <= 0) {
            throw new DomainRuleViolationException("arrival_minutes должен быть больше нуля");
        }
        if (resolutionMinutes <= 0) {
            throw new DomainRuleViolationException("resolution_minutes должен быть больше нуля");
        }
    }

    @Override
    public UUID id() {
        return id;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public Priority priority() {
        return priority;
    }

    public long reactionMinutes() {
        return reactionMinutes;
    }

    public long arrivalMinutes() {
        return arrivalMinutes;
    }

    public long resolutionMinutes() {
        return resolutionMinutes;
    }

    public Map<String, Object> workingHours() {
        return workingHours;
    }

    public EntityStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
