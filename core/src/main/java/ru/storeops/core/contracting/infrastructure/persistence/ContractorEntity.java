package ru.storeops.core.contracting.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** JPA-модель таблицы contractor (V1__init.sql). */
@Entity
@Table(name = "contractor")
public class ContractorEntity {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "inn", length = 12)
    private String inn;

    @Column(name = "phone", length = 32)
    private String phone;

    @Column(name = "email")
    private String email;

    @Column(name = "contact_person")
    private String contactPerson;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ContractorEntity() {
    }

    public ContractorEntity(UUID id, String name, String inn, String phone, String email,
                            String contactPerson, String status, Instant createdAt, Instant updatedAt) {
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

    public String status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public void update(String name, String inn, String phone, String email, String contactPerson,
                       Instant updatedAt) {
        this.name = name;
        this.inn = inn;
        this.phone = phone;
        this.email = email;
        this.contactPerson = contactPerson;
        this.updatedAt = updatedAt;
    }

    public void archive(Instant updatedAt) {
        this.status = "ARCHIVED";
        this.updatedAt = updatedAt;
    }
}
