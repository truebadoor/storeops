package ru.storeops.core.identity.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.identity.application.dto.UserSnapshot;

/** Port to the identity context: user lookup for validations and recipient resolution. */
public interface UserLookupPort {

    Optional<UserSnapshot> findById(UUID userId);

    /** Active users with the role, optionally restricted to a network scope (null = any network). */
    List<UserSnapshot> findActiveByRoleAndNetwork(String roleName, UUID networkId);

    /** Active users with the role scoped to a contractor (for contractor managers/technicians). */
    List<UserSnapshot> findActiveByRoleAndContractor(String roleName, UUID contractorId);
}
