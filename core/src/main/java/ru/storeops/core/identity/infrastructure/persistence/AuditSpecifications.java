package ru.storeops.core.identity.infrastructure.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Динамические фильтры журнала аудита (GET /api/audit). */
final class AuditSpecifications {

    private AuditSpecifications() {
    }

    static Specification<AuditEntryRecord> of(String entityType, String entityId, String action,
                                              UUID networkId, Instant from, Instant to) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (entityType != null) {
                predicates.add(cb.equal(root.get("entityType"), entityType));
            }
            if (entityId != null) {
                predicates.add(cb.equal(root.get("entityId"), entityId));
            }
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (networkId != null) {
                predicates.add(cb.equal(root.get("networkId"), networkId));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), to));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }
}
