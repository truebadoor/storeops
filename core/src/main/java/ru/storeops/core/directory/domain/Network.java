package ru.storeops.core.directory.domain;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Торговая сеть. Агрегат-корень справочника верхнего уровня. */
public class Network extends AggregateRoot {

    private final UUID id;
    private String code;
    private String name;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private Network(UUID id, String code, String name, EntityStatus status, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Network create(UUID id, String code, String name, Instant now) {
        validate(code, name);
        return new Network(id, code.trim(), name.trim(), EntityStatus.ACTIVE, now, now);
    }

    /** Восстановление агрегата из репозитория. */
    public static Network rehydrate(UUID id, String code, String name, EntityStatus status,
                                    Instant createdAt, Instant updatedAt) {
        return new Network(id, code, name, status, createdAt, updatedAt);
    }

    public void rename(String newCode, String newName, Instant now) {
        validate(newCode, newName);
        this.code = newCode.trim();
        this.name = newName.trim();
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

    private static void validate(String code, String name) {
        if (code == null || code.isBlank()) {
            throw new DomainRuleViolationException("Код сети обязателен");
        }
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название сети обязательно");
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
