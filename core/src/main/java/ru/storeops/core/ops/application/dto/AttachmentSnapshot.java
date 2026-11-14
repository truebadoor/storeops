package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Вложение наряда/визита для API (OpenAPI AttachmentView; агрегат fulfillment-контекста). */
public record AttachmentSnapshot(
        UUID id,
        UUID workOrderId,
        UUID visitId,
        String kind,
        String contentType,
        long sizeBytes,
        String originalName,
        UUID uploadedBy,
        Instant uploadedAt,
        String downloadUrl) {
}
