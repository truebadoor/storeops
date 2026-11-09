package ru.storeops.core.directory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Единица оборудования в магазине (холодильник, HVAC, электрощитовая и т.п.). */
public class Equipment extends AggregateRoot {

    private final UUID id;
    private UUID storeId;
    private String code;
    private String name;
    private EquipmentKind kind;
    private String model;
    private String serialNumber;
    private String qrCode;
    private LocalDate installedAt;
    private LocalDate warrantyUntil;
    private EquipmentStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private Equipment(UUID id, UUID storeId, String code, String name, EquipmentKind kind, String model,
                      String serialNumber, String qrCode, LocalDate installedAt, LocalDate warrantyUntil,
                      EquipmentStatus status, Instant createdAt, Instant updatedAt) {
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

    public static Equipment create(UUID id, UUID storeId, String code, String name, EquipmentKind kind,
                                   String model, String serialNumber, String qrCode,
                                   LocalDate installedAt, LocalDate warrantyUntil, Instant now) {
        validate(storeId, code, name, kind);
        if (installedAt != null && warrantyUntil != null && warrantyUntil.isBefore(installedAt)) {
            throw new DomainRuleViolationException("Гарантия не может заканчиваться раньше даты установки");
        }
        return new Equipment(id, storeId, code.trim(), name.trim(), kind,
                normalize(model), normalize(serialNumber), normalize(qrCode),
                installedAt, warrantyUntil, EquipmentStatus.ACTIVE, now, now);
    }

    public static Equipment rehydrate(UUID id, UUID storeId, String code, String name, EquipmentKind kind,
                                      String model, String serialNumber, String qrCode,
                                      LocalDate installedAt, LocalDate warrantyUntil, EquipmentStatus status,
                                      Instant createdAt, Instant updatedAt) {
        return new Equipment(id, storeId, code, name, kind, model, serialNumber, qrCode,
                installedAt, warrantyUntil, status, createdAt, updatedAt);
    }

    public void update(UUID newStoreId, String newCode, String newName, EquipmentKind newKind,
                       String newModel, String newSerialNumber, String newQrCode,
                       LocalDate newInstalledAt, LocalDate newWarrantyUntil, Instant now) {
        validate(newStoreId, newCode, newName, newKind);
        if (newInstalledAt != null && newWarrantyUntil != null && newWarrantyUntil.isBefore(newInstalledAt)) {
            throw new DomainRuleViolationException("Гарантия не может заканчиваться раньше даты установки");
        }
        this.storeId = newStoreId;
        this.code = newCode.trim();
        this.name = newName.trim();
        this.kind = newKind;
        this.model = normalize(newModel);
        this.serialNumber = normalize(newSerialNumber);
        this.qrCode = normalize(newQrCode);
        this.installedAt = newInstalledAt;
        this.warrantyUntil = newWarrantyUntil;
        this.updatedAt = now;
    }

    /** Идемпотентна: повторная архивация не меняет состояние (включая updatedAt). */
    public void archive(Instant now) {
        if (this.status == EquipmentStatus.ARCHIVED) {
            return;
        }
        this.status = EquipmentStatus.ARCHIVED;
        this.updatedAt = now;
    }

    private static void validate(UUID storeId, String code, String name, EquipmentKind kind) {
        if (storeId == null) {
            throw new DomainRuleViolationException("Оборудование должно принадлежать магазину");
        }
        if (code == null || code.isBlank()) {
            throw new DomainRuleViolationException("Код оборудования обязателен");
        }
        if (name == null || name.isBlank()) {
            throw new DomainRuleViolationException("Название оборудования обязательно");
        }
        if (kind == null) {
            throw new DomainRuleViolationException("Тип оборудования обязателен");
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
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

    public EquipmentKind kind() {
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

    public EquipmentStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
