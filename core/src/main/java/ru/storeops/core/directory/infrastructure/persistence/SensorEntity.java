package ru.storeops.core.directory.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** JPA-модель таблицы sensor (V1__init.sql). */
@Entity
@Table(name = "sensor")
public class SensorEntity {

    @Id
    private UUID id;

    @Column(name = "equipment_id", nullable = false)
    private UUID equipmentId;

    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    @Column(name = "code", nullable = false, length = 64)
    private String code;

    @Column(name = "kind", nullable = false, length = 64)
    private String kind;

    @Column(name = "unit", length = 16)
    private String unit;

    @Column(name = "min_value", precision = 12, scale = 3)
    private BigDecimal minValue;

    @Column(name = "max_value", precision = 12, scale = 3)
    private BigDecimal maxValue;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SensorEntity() {
    }

    public SensorEntity(UUID id, UUID equipmentId, UUID storeId, String code, String kind, String unit,
                        BigDecimal minValue, BigDecimal maxValue, String status,
                        Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.equipmentId = equipmentId;
        this.storeId = storeId;
        this.code = code;
        this.kind = kind;
        this.unit = unit;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() {
        return id;
    }

    public UUID equipmentId() {
        return equipmentId;
    }

    public UUID storeId() {
        return storeId;
    }

    public String code() {
        return code;
    }

    public String kind() {
        return kind;
    }

    public String unit() {
        return unit;
    }

    public BigDecimal minValue() {
        return minValue;
    }

    public BigDecimal maxValue() {
        return maxValue;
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

    public void update(UUID equipmentId, UUID storeId, String code, String kind, String unit,
                       BigDecimal minValue, BigDecimal maxValue, Instant updatedAt) {
        this.equipmentId = equipmentId;
        this.storeId = storeId;
        this.code = code;
        this.kind = kind;
        this.unit = unit;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.updatedAt = updatedAt;
    }

    public void archive(Instant updatedAt) {
        this.status = "ARCHIVED";
        this.updatedAt = updatedAt;
    }
}
