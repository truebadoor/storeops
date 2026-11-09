package ru.storeops.core.directory.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** JPA-модель таблицы store (V1__init.sql). */
@Entity
@Table(name = "store")
public class StoreEntity {

    @Id
    private UUID id;

    @Column(name = "network_id", nullable = false)
    private UUID networkId;

    @Column(name = "service_zone_id")
    private UUID serviceZoneId;

    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "latitude", precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StoreEntity() {
    }

    public StoreEntity(UUID id, UUID networkId, UUID serviceZoneId, String code, String name, String address,
                       BigDecimal latitude, BigDecimal longitude, String timezone, String status,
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

    public String status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public void update(UUID networkId, UUID serviceZoneId, String code, String name, String address,
                       BigDecimal latitude, BigDecimal longitude, String timezone, Instant updatedAt) {
        this.networkId = networkId;
        this.serviceZoneId = serviceZoneId;
        this.code = code;
        this.name = name;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.timezone = timezone;
        this.updatedAt = updatedAt;
    }

    public void archive(Instant updatedAt) {
        this.status = "ARCHIVED";
        this.updatedAt = updatedAt;
    }
}
