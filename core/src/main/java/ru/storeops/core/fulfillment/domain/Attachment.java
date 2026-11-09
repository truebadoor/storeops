package ru.storeops.core.fulfillment.domain;

import java.time.Instant;
import java.util.UUID;

/** Photo/document stored via {@code StoragePort}, referenced by a row in {@code attachment}. */
public class Attachment {

    private final UUID id;
    private final UUID workOrderId;
    private final UUID visitId;
    private final AttachmentKind kind;
    private final String storageKey;
    private final String contentType;
    private final long sizeBytes;
    private final String originalName;
    private final UUID uploadedBy;
    private final Instant uploadedAt;

    private Attachment(UUID id, UUID workOrderId, UUID visitId, AttachmentKind kind, String storageKey,
                       String contentType, long sizeBytes, String originalName, UUID uploadedBy,
                       Instant uploadedAt) {
        this.id = id;
        this.workOrderId = workOrderId;
        this.visitId = visitId;
        this.kind = kind;
        this.storageKey = storageKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.originalName = originalName;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = uploadedAt;
    }

    public static Attachment create(UUID id, UUID workOrderId, UUID visitId, AttachmentKind kind,
                                    String storageKey, String contentType, long sizeBytes,
                                    String originalName, UUID uploadedBy, Instant uploadedAt) {
        if (kind == null) {
            throw new IllegalArgumentException("Тип вложения обязателен");
        }
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Ключ хранилища обязателен");
        }
        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException("Content-Type вложения обязателен");
        }
        if (sizeBytes < 0) {
            throw new IllegalArgumentException("Размер вложения не может быть отрицательным");
        }
        if (workOrderId == null && visitId == null) {
            throw new IllegalArgumentException("Вложение должно ссылаться на наряд или визит");
        }
        return new Attachment(id, workOrderId, visitId, kind, storageKey, contentType, sizeBytes,
                originalName, uploadedBy, uploadedAt);
    }

    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public UUID visitId() {
        return visitId;
    }

    public AttachmentKind kind() {
        return kind;
    }

    public String storageKey() {
        return storageKey;
    }

    public String contentType() {
        return contentType;
    }

    public long sizeBytes() {
        return sizeBytes;
    }

    public String originalName() {
        return originalName;
    }

    public UUID uploadedBy() {
        return uploadedBy;
    }

    public Instant uploadedAt() {
        return uploadedAt;
    }
}
