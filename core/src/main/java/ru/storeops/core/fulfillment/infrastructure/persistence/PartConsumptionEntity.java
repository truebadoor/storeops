package ru.storeops.core.fulfillment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.PartConsumption;

/** JPA model of {@code part_consumption}. */
@Entity
@Table(name = "part_consumption")
public class PartConsumptionEntity {

    @Id
    private UUID id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "part_code")
    private String partCode;

    @Column(name = "quantity", nullable = false, precision = 10, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit", nullable = false)
    private String unit;

    @Column(name = "unit_price", precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "comment")
    private String comment;

    @Column(name = "recorded_by")
    private UUID recordedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PartConsumptionEntity() {
    }

    static PartConsumptionEntity fromDomain(PartConsumption part) {
        PartConsumptionEntity entity = new PartConsumptionEntity();
        entity.id = part.id();
        entity.workOrderId = part.workOrderId();
        entity.name = part.name();
        entity.partCode = part.partCode();
        entity.quantity = part.quantity();
        entity.unit = part.unit();
        entity.unitPrice = part.unitPrice();
        entity.comment = part.comment();
        entity.recordedBy = part.recordedBy();
        entity.createdAt = part.createdAt();
        return entity;
    }

    PartConsumption toDomain() {
        // invariant quantity > 0 гарантирован CHECK-ом БД; create() повторно валидирует
        return PartConsumption.create(id, workOrderId, name, partCode, quantity, unit,
                unitPrice, comment, recordedBy, createdAt);
    }
}
