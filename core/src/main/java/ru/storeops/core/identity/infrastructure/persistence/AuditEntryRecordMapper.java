package ru.storeops.core.identity.infrastructure.persistence;

import ru.storeops.core.identity.domain.AuditEntry;

/** Ручной маппер домен ↔ JPA (AuditEntry ↔ audit_log). */
final class AuditEntryRecordMapper {

    private AuditEntryRecordMapper() {
    }

    static AuditEntryRecord toRecord(AuditEntry entry) {
        var record = new AuditEntryRecord();
        record.occurredAt(entry.occurredAt());
        record.actorUserId(entry.actorUserId());
        record.actorUsername(entry.actorUsername());
        record.action(entry.action());
        record.entityType(entry.entityType());
        record.entityId(entry.entityId());
        record.networkId(entry.networkId());
        record.payload(entry.payload());
        return record;
    }

    static AuditEntry toDomain(AuditEntryRecord record) {
        return new AuditEntry(
                record.id(),
                record.occurredAt(),
                record.actorUserId(),
                record.actorUsername(),
                record.action(),
                record.entityType(),
                record.entityId(),
                record.networkId(),
                record.payload());
    }
}
