package ru.storeops.core.identity.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Spring Data доступ к audit_log (только INSERT и SELECT — таблица append-only). */
public interface SpringDataAuditEntryRepository
        extends JpaRepository<AuditEntryRecord, Long>, JpaSpecificationExecutor<AuditEntryRecord> {
}
