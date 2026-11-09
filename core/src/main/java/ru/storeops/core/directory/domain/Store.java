package ru.storeops.core.directory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Магазин сети. Принадлежит сети, опционально входит в сервисную зону. */
public class Store extends AggregateRoot {

    private final UUID id;
    private UUID networkId;
    private UUID serviceZoneId;
    private String code;
    private String name;
    private String address;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String timezone;
    private EntityStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private Store(UUID id, UUID networkId, UUID serviceZoneId, String code, String name, String address,
                  BigDecimal latitude, BigDecimal longitude, String timezone, EntityStatus status,
                  Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.networkId = networkId;
        this.serviceZoneId = serviceZoneId;
        this.code = code;
        this.name = name;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.timezone = timezone;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Store create(UUID id, UUID networkId, UUID serviceZoneId, String code, String name,
                               String address, BigDecimal latitude, BigDecimal longitude,
                               String timezone, Instant now) {
        validate(networkId, code, name, timezone);
        return new Store(id, networkId, serviceZoneId, code.trim(), name.trim(),
                normalize(address), latitude, longitude,
                timezone == null ? "Europe/Moscow" : timezone.trim(),
                EntityStatus.ACTIVE, now, now);
    }

    public static Store rehydrate(UUID id, UUID networkId, UUID serviceZoneId, String code, String name,
                                  String address, BigDecimal latitude, BigDecimal longitude,
                                  String timezone, EntityStatus status, Instant createdAt, Instant updatedAt) {
        return new Store(id, networkId, serviceZoneId, code, name, address, latitude, longitude,
                timezone, status, createdAt, updatedAt);
    }

    public void update(UUID newNetworkId, UUID newServiceZoneId, String newCode, String newName,
                       String newAddress, BigDecimal newLatitude, BigDecimal newLongitude,
                       String newTimezone, Instant now) {
        validate(newNetworkId, newCode, newName, newTimezone);
        this.networkId = newNetworkId;
        this.serviceZoneId = newServiceZoneId;
        this.code = newCode.trim();
        this.name = newName.trim();
        this.address = normalize(newAddress);
        this.latitude = newLatitude;
        this.longitude = newLongitude;
        this.timezone = newTimezone == null ? timezone : newTimezone.trim();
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

    private static void validate(UUID networkId, String code, String name, String timezone) {
        if (networkId == null) {
            throw new DomainRuleViolationException("Магазин должен принадлежать сети");
        }
        if (code == null || code.isBlank()) {
            throw new DomainRuleViolationException("Код магазина обязателен");
        }
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название магазина обязательно");
        }
        if (timezone != null && timezone.isBlank()) {
            throw new DomainRuleViolationException("Часовой пояс магазина не может быть пустым");
        }
    }

    private static String normalize(String address) {
        return address == null || address.isBlank() ? null : address.trim();
    }

    @Override
    public UUID id() {
        return id;
    }

    public UUID networkId() {
        return networkId;
    }

    public UUID serviceZoneId() {
        return serviceZoneId;
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public String address() {
        return address;
    }

    public BigDecimal latitude() {
        return latitude;
    }

    public BigDecimal longitude() {
        return longitude;
    }

    public String timezone() {
        return timezone;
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
