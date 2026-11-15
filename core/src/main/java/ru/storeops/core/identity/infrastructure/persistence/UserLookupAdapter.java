package ru.storeops.core.identity.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.shared.domain.Role;

/**
 * Адаптер published-language порта identity: lookup пользователей для ops/flow
 * (назначение техников, получатели уведомлений). Только активные пользователи
 * в ролевых выборках.
 */
@Component
@Transactional(readOnly = true)
public class UserLookupAdapter implements UserLookupPort {

    private final SpringDataUserRepository data;

    public UserLookupAdapter(SpringDataUserRepository data) {
        this.data = data;
    }

    @Override
    public Optional<UserSnapshot> findById(UUID userId) {
        return data.findById(userId).map(this::toSnapshot);
    }

    @Override
    public List<UserSnapshot> findActiveByRoleAndNetwork(String roleName, UUID networkId) {
        Role role = parseRole(roleName);
        if (role == null) {
            return List.of();
        }
        Specification<UserRecord> spec = UserSpecifications.of(role, networkId, null, true);
        return data.findAll(spec).stream().map(this::toSnapshot).toList();
    }

    @Override
    public List<UserSnapshot> findActiveByRoleAndContractor(String roleName, UUID contractorId) {
        Role role = parseRole(roleName);
        if (role == null || contractorId == null) {
            return List.of();
        }
        Specification<UserRecord> spec = UserSpecifications.of(role, null, contractorId, true);
        return data.findAll(spec).stream().map(this::toSnapshot).toList();
    }

    @Override
    public Map<UUID, String> findNamesByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return data.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserRecord::id, UserRecord::fullName, (a, b) -> a));
    }

    private Role parseRole(String roleName) {
        if (roleName == null) {
            return null;
        }
        try {
            return Role.valueOf(roleName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private UserSnapshot toSnapshot(UserRecord record) {
        return new UserSnapshot(
                record.id(),
                record.username(),
                record.fullName(),
                record.roles().stream().map(Enum::name).collect(java.util.stream.Collectors.toUnmodifiableSet()),
                record.networkId(),
                record.storeId(),
                record.contractorId(),
                record.isActive());
    }
}
