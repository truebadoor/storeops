package ru.storeops.core.fulfillment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.ActStatus;

/** JPA model of {@code act}; network/contractor/store are denormalized scope columns (V130). */
@Entity
@Table(name = "act")
public class ActEntity {

    @Id
    private UUID id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "number", nullable = false)
    private String number;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    /** char(3) в БД (ISO 4217), поэтому JdbcTypeCode CHAR — иначе validate ждёт varchar. */
    @JdbcTypeCode(java.sql.Types.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "status", nullable = false)
    private String status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", columnDefinition = "jsonb")
    private Map<String, Object> payload;

    @Column(name = "network_id")
    private UUID networkId;

    @Column(name = "contractor_id")
    private UUID contractorId;

    @Column(name = "store_id")
    private UUID storeId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "confirmed_by")
    private UUID confirmedBy;

    protected ActEntity() {
    }

    static ActEntity fromDomain(Act act) {
        ActEntity entity = new ActEntity();
        entity.id = act.id();
        entity.workOrderId = act.workOrderId();
        entity.number = act.number();
        entity.amount = act.amount();
        entity.currency = act.currency();
        entity.status = act.status().name();
        entity.payload = act.payload();
        entity.networkId = act.networkId();
        entity.contractorId = act.contractorId();
        entity.storeId = act.storeId();
        entity.createdAt = act.createdAt();
        entity.confirmedAt = act.confirmedAt();
        entity.confirmedBy = act.confirmedBy();
        return entity;
    }

    void apply(Act act) {
        this.amount = act.amount();
        this.status = act.status().name();
        this.payload = act.payload();
        this.confirmedAt = act.confirmedAt();
        this.confirmedBy = act.confirmedBy();
    }

    Act toDomain() {
        return Act.rehydrate(id, workOrderId, number, networkId, contractorId, storeId, amount,
                currency, payload, ActStatus.valueOf(status), createdAt, confirmedAt, confirmedBy);
    }
}
