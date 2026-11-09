package ru.storeops.core.identity.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт append-only журнала аудита (реализация — infrastructure.persistence). */
public interface AuditEntryRepository {

    AuditEntry save(AuditEntry entry);

    Page<AuditEntry> search(AuditSearchCriteria criteria, Pageable pageable);
}
