package ru.storeops.core.identity.infrastructure.persistence;

import java.util.ArrayList;
import org.springframework.data.jpa.domain.Specification;
import ru.storeops.core.identity.domain.UserSearchCriteria;
import ru.storeops.core.shared.domain.Role;

/** Динамические фильтры списка пользователей (GET /api/users, UserLookupPort). */
final class UserSpecifications {

    private UserSpecifications() {
    }

    static Specification<UserRecord> of(Role role, java.util.UUID networkId,
                                        java.util.UUID contractorId, Boolean isActive) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            if (role != null) {
                predicates.add(cb.equal(root.join("roles"), role));
            }
            if (networkId != null) {
                predicates.add(cb.equal(root.get("networkId"), networkId));
            }
            if (contractorId != null) {
                predicates.add(cb.equal(root.get("contractorId"), contractorId));
            }
            if (isActive != null) {
                predicates.add(cb.equal(root.get("isActive"), isActive));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    static Specification<UserRecord> of(UserSearchCriteria criteria) {
        return of(criteria.role(), criteria.networkId(), criteria.contractorId(), criteria.isActive());
    }
}
