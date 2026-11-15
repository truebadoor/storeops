package ru.storeops.core.identity.application.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;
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

    /**
     * Имена пользователей (batch) для обогащения read-model (#79): createdBy / актёры истории /
     * решения приёмок. Неизвестные id в карте отсутствуют; пустой вход → пустая карта.
     * Default — пустая карта: порт published-language, старые фейки/моки совместимы.
     */
    default Map<UUID, String> findNamesByIds(Collection<UUID> userIds) {
        return Map.of();
    }
}
