package ru.storeops.core.contracting.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA-модель таблицы contract (V1__init.sql). Зоны — в contract_zone (ContractZoneEntity). */
@Entity
@Table(name = "contract")
public class ContractEntity {

    @Id
    private UUID id;

    @Column(name = "contractor_id", nullable = false)
    private UUID contractorId;

    @Column(name = "network_id", nullable = false)
    private UUID networkId;

    @Column(name = "number", nullable = false, length = 64)
    private String number;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_until", nullable = false)
    private LocalDate validUntil;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ContractEntity() {
    }

    public ContractEntity(UUID id, UUID contractorId, UUID networkId, String number,
                          LocalDate validFrom, LocalDate validUntil, String status,
                          Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.contractorId = contractorId;
        this.networkId = networkId;
        this.number = number;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() {
        return id;
    }

    public UUID contractorId() {
        return contractorId;
    }

    public UUID networkId() {
        return networkId;
    }

    public String number() {
        return number;
    }

    public LocalDate validFrom() {
        return validFrom;
    }

    public LocalDate validUntil() {
        return validUntil;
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

    public void update(String number, LocalDate validFrom, LocalDate validUntil, Instant updatedAt) {
        this.number = number;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.updatedAt = updatedAt;
    }

    public void changeStatus(String status, Instant updatedAt) {
        this.status = status;
        this.updatedAt = updatedAt;
    }
}
