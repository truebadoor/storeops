package ru.storeops.core.directory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Датчик на оборудовании (справочник пилота; телеметрия — фаза 2).
 * Принадлежит оборудованию и магазину одновременно (denormalized store_id — по схеме V1).
 */
public class Sensor extends AggregateRoot {

    private final UUID id;
    private UUID equipmentId;
    private UUID storeId;
    private String code;
    private String kind;
    private String unit;
    private BigDecimal minValue;
    private BigDecimal maxValue;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private Sensor(UUID id, UUID equipmentId, UUID storeId, String code, String kind, String unit,
                   BigDecimal minValue, BigDecimal maxValue, EntityStatus status,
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

    public static Sensor create(UUID id, UUID equipmentId, UUID storeId, String code, String kind,
                                String unit, BigDecimal minValue, BigDecimal maxValue, Instant now) {
        validate(equipmentId, storeId, code, kind);
        if (minValue != null && maxValue != null && minValue.compareTo(maxValue) > 0) {
            throw new DomainRuleViolationException("Минимальное значение не может быть больше максимального");
        }
        return new Sensor(id, equipmentId, storeId, code.trim(), kind.trim(),
                normalize(unit), minValue, maxValue, EntityStatus.ACTIVE, now, now);
    }

    public static Sensor rehydrate(UUID id, UUID equipmentId, UUID storeId, String code, String kind,
                                   String unit, BigDecimal minValue, BigDecimal maxValue, EntityStatus status,
                                   Instant createdAt, Instant updatedAt) {
        return new Sensor(id, equipmentId, storeId, code, kind, unit, minValue, maxValue,
                status, createdAt, updatedAt);
    }

    public void update(UUID newEquipmentId, UUID newStoreId, String newCode, String newKind,
                       String newUnit, BigDecimal newMinValue, BigDecimal newMaxValue, Instant now) {
        validate(newEquipmentId, newStoreId, newCode, newKind);
        if (newMinValue != null && newMaxValue != null && newMinValue.compareTo(newMaxValue) > 0) {
            throw new DomainRuleViolationException("Минимальное значение не может быть больше максимального");
        }
        this.equipmentId = newEquipmentId;
        this.storeId = newStoreId;
        this.code = newCode.trim();
        this.kind = newKind.trim();
        this.unit = normalize(newUnit);
        this.minValue = newMinValue;
        this.maxValue = newMaxValue;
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

    private static void validate(UUID equipmentId, UUID storeId, String code, String kind) {
        if (equipmentId == null) {
            throw new DomainRuleViolationException("Датчик должен принадлежать оборудованию");
        }
        if (storeId == null) {
            throw new DomainRuleViolationException("Датчик должен принадлежать магазину");
        }
        if (code == null || code.isBlank()) {
            throw new DomainRuleViolationException("Код датчика обязателен");
        }
        if (kind == null || kind.isBlank()) {
            throw new DomainRuleViolationException("Тип датчика обязателен");
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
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
