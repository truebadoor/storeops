package ru.storeops.core.directory.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA-модель таблицы equipment (V1__init.sql). */
@Entity
@Table(name = "equipment")
public class EquipmentEntity {

    @Id
    private UUID id;

    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    @Column(name = "code", nullable = false, length = 64)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "kind", nullable = false, length = 64)
    private String kind;

    @Column(name = "model", length = 128)
    private String model;

    @Column(name = "serial_number", length = 128)
    private String serialNumber;

    @Column(name = "qr_code", length = 128)
    private String qrCode;

    @Column(name = "installed_at")
    private LocalDate installedAt;

    @Column(name = "warranty_until")
    private LocalDate warrantyUntil;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected EquipmentEntity() {
    }

    public EquipmentEntity(UUID id, UUID storeId, String code, String name, String kind, String model,
                           String serialNumber, String qrCode, LocalDate installedAt, LocalDate warrantyUntil,
                           String status, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.storeId = storeId;
        this.code = code;
        this.name = name;
        this.kind = kind;
        this.model = model;
        this.serialNumber = serialNumber;
        this.qrCode = qrCode;
        this.installedAt = installedAt;
        this.warrantyUntil = warrantyUntil;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() {
        return id;
    }

    public UUID storeId() {
        return storeId;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String kind() {
        return kind;
    }

    public String model() {
        return model;
    }

    public String serialNumber() {
        return serialNumber;
    }

    public String qrCode() {
        return qrCode;
    }

    public LocalDate installedAt() {
        return installedAt;
    }

    public LocalDate warrantyUntil() {
        return warrantyUntil;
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

    public void update(UUID storeId, String code, String name, String kind, String model,
                       String serialNumber, String qrCode, LocalDate installedAt, LocalDate warrantyUntil,
                       Instant updatedAt) {
        this.storeId = storeId;
        this.code = code;
        this.name = name;
        this.kind = kind;
        this.model = model;
        this.serialNumber = serialNumber;
        this.qrCode = qrCode;
        this.installedAt = installedAt;
        this.warrantyUntil = warrantyUntil;
        this.updatedAt = updatedAt;
    }

    public void archive(Instant updatedAt) {
        this.status = "ARCHIVED";
        this.updatedAt = updatedAt;
    }
}
