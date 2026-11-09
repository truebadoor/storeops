package ru.storeops.core.identity.application;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.identity.domain.AuditEntry;
import ru.storeops.core.identity.domain.AuditEntryRepository;
import ru.storeops.core.identity.domain.AuditSearchCriteria;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.Role;

/**
 * Чтение журнала аудита: GET /api/audit — ADMIN, DISPATCHER, OPERATIONS_HEAD.
 * Журнал read-only: записи создаёт только {@link AuditWriter}.
 */
@Service
public class AuditQueryService {

    private final AuditEntryRepository repository;
    private final CurrentUserPort currentUserPort;

    public AuditQueryService(AuditEntryRepository repository, CurrentUserPort currentUserPort) {
        this.repository = repository;
        this.currentUserPort = currentUserPort;
    }

    @Transactional(readOnly = true)
    public Page<AuditEntry> search(AuditSearchCriteria criteria,
                                   ru.storeops.core.shared.application.PageRequest request) {
        currentUserPort.requireRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD);
        return repository.search(criteria, request.toPageable());
    }
}
