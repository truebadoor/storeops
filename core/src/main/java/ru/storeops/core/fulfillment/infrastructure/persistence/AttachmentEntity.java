package ru.storeops.core.fulfillment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.AttachmentKind;

/** JPA model of {@code attachment} (photos of visits, documents). */
@Entity
@Table(name = "attachment")
public class AttachmentEntity {

    @Id
    private UUID id;

    @Column(name = "work_order_id")
    private UUID workOrderId;

    @Column(name = "visit_id")
    private UUID visitId;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "storage_key", nullable = false)
    private String storageKey;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "original_name")
    private String originalName;

    @Column(name = "uploaded_by")
    private UUID uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    protected AttachmentEntity() {
    }

    static AttachmentEntity fromDomain(Attachment attachment) {
        AttachmentEntity entity = new AttachmentEntity();
        entity.id = attachment.id();
        entity.workOrderId = attachment.workOrderId();
        entity.visitId = attachment.visitId();
        entity.kind = attachment.kind().name();
        entity.storageKey = attachment.storageKey();
        entity.contentType = attachment.contentType();
        entity.sizeBytes = attachment.sizeBytes();
        entity.originalName = attachment.originalName();
        entity.uploadedBy = attachment.uploadedBy();
        entity.uploadedAt = attachment.uploadedAt();
        return entity;
    }

    Attachment toDomain() {
        return Attachment.create(id, workOrderId, visitId, AttachmentKind.valueOf(kind), storageKey,
                contentType, sizeBytes, originalName, uploadedBy, uploadedAt);
    }
}
