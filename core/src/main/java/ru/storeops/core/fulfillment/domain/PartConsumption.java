package ru.storeops.core.fulfillment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Part consumption recorded during a visit ({@code part_consumption}); quantity must be positive. */
public class PartConsumption {

    private final UUID id;
    private final UUID workOrderId;
    private final String name;
    private final String partCode;
    private final BigDecimal quantity;
    private final String unit;
    private final BigDecimal unitPrice;
    private final String comment;
    private final UUID recordedBy;
    private final Instant createdAt;

    private PartConsumption(UUID id, UUID workOrderId, String name, String partCode, BigDecimal quantity,
                            String unit, BigDecimal unitPrice, String comment, UUID recordedBy,
                            Instant createdAt) {
        this.id = id;
        this.workOrderId = workOrderId;
        this.name = name;
        this.partCode = partCode;
        this.quantity = quantity;
        this.unit = unit;
        this.unitPrice = unitPrice;
        this.comment = comment;
        this.recordedBy = recordedBy;
        this.createdAt = createdAt;
    }

    public static PartConsumption create(UUID id, UUID workOrderId, String name, String partCode,
                                         BigDecimal quantity, String unit, BigDecimal unitPrice,
                                         String comment, UUID recordedBy, Instant createdAt) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Укажите наименование запчасти");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Количество запчасти должно быть больше нуля");
        }
        String effectiveUnit = unit == null || unit.isBlank() ? "шт" : unit;
        return new PartConsumption(id, workOrderId, name, partCode, quantity, effectiveUnit,
                unitPrice, comment, recordedBy, createdAt);
    }

    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public String name() {
        return name;
    }

    public String partCode() {
        return partCode;
    }

    public BigDecimal quantity() {
        return quantity;
    }

    public String unit() {
        return unit;
    }

    public BigDecimal unitPrice() {
        return unitPrice;
    }

    public String comment() {
        return comment;
    }

    public UUID recordedBy() {
        return recordedBy;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
