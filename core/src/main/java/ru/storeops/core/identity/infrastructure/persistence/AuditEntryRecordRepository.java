package ru.storeops.core.identity.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.identity.domain.AuditEntry;
import ru.storeops.core.identity.domain.AuditEntryRepository;
import ru.storeops.core.identity.domain.AuditSearchCriteria;

/** Адаптер доменного порта {@link AuditEntryRepository} на Spring Data / audit_log. */
@Repository
@Transactional
public class AuditEntryRecordRepository implements AuditEntryRepository {

    private final SpringDataAuditEntryRepository data;

    public AuditEntryRecordRepository(SpringDataAuditEntryRepository data) {
        this.data = data;
    }

    @Override
    public AuditEntry save(AuditEntry entry) {
        return AuditEntryRecordMapper.toDomain(data.save(AuditEntryRecordMapper.toRecord(entry)));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditEntry> search(AuditSearchCriteria criteria, Pageable pageable) {
        return data.findAll(AuditSpecifications.of(criteria.entityType(), criteria.entityId(),
                        criteria.action(), criteria.networkId(), criteria.from(), criteria.to()),
                pageable).map(AuditEntryRecordMapper::toDomain);
    }
}
