package ru.storeops.core.identity.application.dto;

import java.util.Set;
import java.util.UUID;

/** Cross-context view of a user (published language of identity). */
public record UserSnapshot(
        UUID id,
        String username,
        String fullName,
        Set<String> roles,
        UUID networkId,
        UUID storeId,
        UUID contractorId,
        boolean isActive) {
}
