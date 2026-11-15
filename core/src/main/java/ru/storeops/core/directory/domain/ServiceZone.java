package ru.storeops.core.directory.domain;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Сервисная зона обслуживания (географический регион для договоров подрядчиков). */
public class ServiceZone extends AggregateRoot {

    private final UUID id;
    private String name;
    private String description;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private ServiceZone(UUID id, String name, String description, EntityStatus status,
                        Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static ServiceZone create(UUID id, String name, String description, Instant now) {
        validate(name);
        return new ServiceZone(id, name.trim(), normalize(description), EntityStatus.ACTIVE, now, now);
    }

    public static ServiceZone rehydrate(UUID id, String name, String description, EntityStatus status,
                                        Instant createdAt, Instant updatedAt) {
        return new ServiceZone(id, name, description, status, createdAt, updatedAt);
    }

    public void update(String newName, String newDescription, Instant now) {
        validate(newName);
        this.name = newName.trim();
        this.description = normalize(newDescription);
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

    private static void validate(String name) {
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название сервисной зоны обязательно");
        }
    }

    private static String normalize(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }

    @Override
    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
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
