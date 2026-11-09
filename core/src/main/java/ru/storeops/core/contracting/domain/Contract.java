package ru.storeops.core.contracting.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Договор сети с подрядчиком + зоны обслуживания (сервисные зоны).
 * Инварианты: valid_until >= valid_from; активация требует хотя бы одну зону;
 * активация допустима только из черновика.
 */
public class Contract extends AggregateRoot {

    private final UUID id;
    private UUID contractorId;
    private UUID networkId;
    private String number;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private ContractStatus status;
    private Set<UUID> zoneIds;
    private final Instant createdAt;
    private Instant updatedAt;

    private Contract(UUID id, UUID contractorId, UUID networkId, String number,
                     LocalDate validFrom, LocalDate validUntil, ContractStatus status,
                     Set<UUID> zoneIds, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.contractorId = contractorId;
        this.networkId = networkId;
        this.number = number;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.status = status;
        this.zoneIds = zoneIds;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Contract create(UUID id, UUID contractorId, UUID networkId, String number,
                                  LocalDate validFrom, LocalDate validUntil, Instant now) {
        validate(contractorId, networkId, number, validFrom, validUntil);
        return new Contract(id, contractorId, networkId, number.trim(), validFrom, validUntil,
                ContractStatus.DRAFT, new LinkedHashSet<>(), now, now);
    }

    public static Contract rehydrate(UUID id, UUID contractorId, UUID networkId, String number,
                                     LocalDate validFrom, LocalDate validUntil, ContractStatus status,
                                     Set<UUID> zoneIds, Instant createdAt, Instant updatedAt) {
        return new Contract(id, contractorId, networkId, number, validFrom, validUntil, status,
                zoneIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(zoneIds), createdAt, updatedAt);
    }

    /** Номер и срок действия; контрагент/сеть после создания не меняются. */
    public void update(String newNumber, LocalDate newValidFrom, LocalDate newValidUntil, Instant now) {
        requireNotTerminated();
        validate(contractorId, networkId, newNumber, newValidFrom, newValidUntil);
        this.number = newNumber.trim();
        this.validFrom = newValidFrom;
        this.validUntil = newValidUntil;
        this.updatedAt = now;
    }

    /** Замена набора зон обслуживания; завершённый договор менять нельзя. */
    public void replaceZones(Set<UUID> newZoneIds, Instant now) {
        requireNotTerminated();
        this.zoneIds = newZoneIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(newZoneIds);
        this.updatedAt = now;
    }

    /**
     * DRAFT → ACTIVE. Требует хотя бы одну зону обслуживания.
     * Повторная активация (или активация расторгнутого) — нарушение правила.
     */
    public void activate(Instant now) {
        if (this.status != ContractStatus.DRAFT) {
            throw new DomainRuleViolationException(
                    "Активировать можно только договор в статусе DRAFT (текущий: %s)".formatted(status));
        }
        if (this.zoneIds.isEmpty()) {
            throw new DomainRuleViolationException("Активация договора требует хотя бы одну зону обслуживания");
        }
        this.status = ContractStatus.ACTIVE;
        this.updatedAt = now;
    }

    /**
     * DRAFT|ACTIVE → TERMINATED. Идемпотентна для уже расторгнутого договора.
     */
    public void terminate(Instant now) {
        if (this.status == ContractStatus.TERMINATED) {
            return;
        }
        this.status = ContractStatus.TERMINATED;
        this.updatedAt = now;
    }

    public boolean isActive() {
        return status == ContractStatus.ACTIVE;
    }

    private void requireNotTerminated() {
        if (this.status == ContractStatus.TERMINATED) {
            throw new DomainRuleViolationException("Расторгнутый договор изменять нельзя");
        }
    }

    private static void validate(UUID contractorId, UUID networkId, String number,
                                 LocalDate validFrom, LocalDate validUntil) {
        if (contractorId == null) {
            throw new DomainRuleViolationException("Договор должен ссылаться на подрядчика");
        }
        if (networkId == null) {
            throw new DomainRuleViolationException("Договор должен ссылаться на сеть");
        }
        if (number == null || number.isBlank()) {
            throw new DomainRuleViolationException("Номер договора обязателен");
        }
        if (validFrom == null || validUntil == null) {
            throw new DomainRuleViolationException("Срок действия договора обязателен");
        }
        if (validUntil.isBefore(validFrom)) {
            throw new DomainRuleViolationException("Дата окончания договора не может быть раньше даты начала");
        }
    }

    @Override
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

    public ContractStatus status() {
        return status;
    }

    public Set<UUID> zoneIds() {
        return Set.copyOf(zoneIds);
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
