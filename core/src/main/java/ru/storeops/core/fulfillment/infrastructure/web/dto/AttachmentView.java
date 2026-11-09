package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Attachment;

/** Attachment representation with the download URL (openapi: AttachmentView). */
public record AttachmentView(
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

    public static AttachmentView from(Attachment attachment) {
        return new AttachmentView(
                attachment.id(),
                attachment.workOrderId(),
                attachment.visitId(),
                attachment.kind().name(),
                attachment.contentType(),
                attachment.sizeBytes(),
                attachment.originalName(),
                attachment.uploadedBy(),
                attachment.uploadedAt(),
                "/api/attachments/" + attachment.id());
    }
}
