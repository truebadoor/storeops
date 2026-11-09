package ru.storeops.core.shared.application.port;

import java.util.List;

import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/**
 * Authenticated user identity with its ABAC scope (ADR-5): an internal user belongs to a
 * network / store, a contractor user belongs to a contractor (visibility of work orders
 * is resolved through contracts' service zones).
 */
public record CurrentUser(
        UUID userId,
        String username,
        String fullName,
        Set<Role> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId) {

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }

    public boolean hasAnyRole(Role... candidates) {
        for (var role : candidates) {
            if (roles.contains(role)) {
                return true;
            }
        }
        return false;
    }

    public boolean isInternal() {
        return contractorId == null;
    }

    public boolean isContractorUser() {
        return contractorId != null;
    }

    public List<String> roleNames() {
        return roles.stream().map(Enum::name).sorted().toList();
    }
}
