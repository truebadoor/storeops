package ru.storeops.core.fulfillment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Act of completed works (Акт выполненных работ): created as DRAFT on work order acceptance,
 * confirmed by the operations staff (export to 1С later). Number format: ACT-YYYY-NNNNNN
 * (from act_number_seq).
 */
public class Act extends AggregateRoot {

    private final UUID id;
    private final UUID workOrderId;
    private final String number;
    private final UUID networkId;
    private final UUID contractorId;
    private final UUID storeId;
    private BigDecimal amount;
    private final String currency;
    private final Map<String, Object> payload;
    private ActStatus status;
    private final Instant createdAt;
    private Instant confirmedAt;
    private UUID confirmedBy;

    private Act(UUID id, UUID workOrderId, String number, UUID networkId, UUID contractorId,
                UUID storeId, BigDecimal amount, String currency, Map<String, Object> payload,
                ActStatus status, Instant createdAt, Instant confirmedAt, UUID confirmedBy) {
        this.id = id;
        this.workOrderId = workOrderId;
        this.number = number;
        this.networkId = networkId;
        this.contractorId = contractorId;
        this.storeId = storeId;
        this.amount = amount;
        this.currency = currency;
        this.payload = payload;
        this.status = status;
        this.createdAt = createdAt;
        this.confirmedAt = confirmedAt;
        this.confirmedBy = confirmedBy;
    }

    /** New DRAFT act with zero amount (точная сумма — на подтверждении). */
    public static Act createDraft(UUID id, UUID workOrderId, String number, UUID networkId,
                                  UUID contractorId, UUID storeId, Instant now) {
        validateNumber(number);
        return new Act(id, workOrderId, number, networkId, contractorId, storeId, BigDecimal.ZERO,
                "RUB", null, ActStatus.DRAFT, now, null, null);
    }

    /** Rehydration from persistence (no invariants re-checked). */
    public static Act rehydrate(UUID id, UUID workOrderId, String number, UUID networkId,
                                UUID contractorId, UUID storeId, BigDecimal amount, String currency,
                                Map<String, Object> payload, ActStatus status, Instant createdAt,
                                Instant confirmedAt, UUID confirmedBy) {
        return new Act(id, workOrderId, number, networkId, contractorId, storeId, amount, currency,
                payload, status, createdAt, confirmedAt, confirmedBy);
    }

    /** Number contract: ACT-YYYY-NNNNNN. */
    public static boolean isValidNumber(String number) {
        return number != null && number.matches("ACT-\\d{4}-\\d{6}");
    }

    private static void validateNumber(String number) {
        if (!isValidNumber(number)) {
            throw new IllegalArgumentException("Номер акта должен иметь формат ACT-YYYY-NNNNNN: " + number);
        }
    }

    /** DRAFT → CONFIRMED; amount from the request optionally overrides the draft zero. */
    public void confirm(BigDecimal amount, UUID confirmedBy, Instant now) {
        if (status != ActStatus.DRAFT) {
            throw new DomainRuleViolationException(
                    "Подтверждение акта недоступно: текущий статус " + status + ", подтверждение возможно только из DRAFT");
        }
        if (amount != null) {
            if (amount.signum() < 0) {
                throw new IllegalArgumentException("Сумма акта не может быть отрицательной");
            }
            this.amount = amount;
        }
        this.status = ActStatus.CONFIRMED;
        this.confirmedAt = now;
        this.confirmedBy = confirmedBy;
    }

    @Override
    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public String number() {
        return number;
    }

    public UUID networkId() {
        return networkId;
    }

    public UUID contractorId() {
        return contractorId;
    }

    public UUID storeId() {
        return storeId;
    }

    public BigDecimal amount() {
        return amount;
    }

    public String currency() {
        return currency;
    }

    public Map<String, Object> payload() {
        return payload;
    }

    public ActStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant confirmedAt() {
        return confirmedAt;
    }

    public UUID confirmedBy() {
        return confirmedBy;
    }
}
