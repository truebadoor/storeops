package ru.storeops.core.contracting.domain;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Подрядчик — внешняя обслуживающая организация. */
public class Contractor extends AggregateRoot {

    private final UUID id;
    private String name;
    private String inn;
    private String phone;
    private String email;
    private String contactPerson;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private Contractor(UUID id, String name, String inn, String phone, String email,
                       String contactPerson, EntityStatus status, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.name = name;
        this.inn = inn;
        this.phone = phone;
        this.email = email;
        this.contactPerson = contactPerson;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Contractor create(UUID id, String name, String inn, String phone, String email,
                                    String contactPerson, Instant now) {
        validate(name, inn);
        return new Contractor(id, name.trim(), normalize(inn), normalize(phone), normalize(email),
                normalize(contactPerson), EntityStatus.ACTIVE, now, now);
    }

    public static Contractor rehydrate(UUID id, String name, String inn, String phone, String email,
                                       String contactPerson, EntityStatus status,
                                       Instant createdAt, Instant updatedAt) {
        return new Contractor(id, name, inn, phone, email, contactPerson, status, createdAt, updatedAt);
    }

    public void update(String newName, String newInn, String newPhone, String newEmail,
                       String newContactPerson, Instant now) {
        validate(newName, newInn);
        this.name = newName.trim();
        this.inn = normalize(newInn);
        this.phone = normalize(newPhone);
        this.email = normalize(newEmail);
        this.contactPerson = normalize(newContactPerson);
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

    private static void validate(String name, String inn) {
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название подрядчика обязательно");
        }
        if (inn != null && !inn.isBlank() && !inn.matches("\\d{10,12}")) {
            throw new DomainRuleViolationException("ИНН должен состоять из 10 или 12 цифр");
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String inn() {
        return inn;
    }

    public String phone() {
        return phone;
    }

    public String email() {
        return email;
    }

    public String contactPerson() {
        return contactPerson;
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
