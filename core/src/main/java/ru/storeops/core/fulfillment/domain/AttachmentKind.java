package ru.storeops.core.fulfillment.domain;

/**
 * Kind of an attachment ({@code attachment.kind}, CHECK in DB). PHOTO_BEFORE / PHOTO_AFTER /
 * CHECKLIST_PHOTO come through the visit photo endpoint; DOCUMENT is reserved for act papers.
 */
public enum AttachmentKind {
    PHOTO_BEFORE,
    PHOTO_AFTER,
    DOCUMENT,
    CHECKLIST_PHOTO
}
