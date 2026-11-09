package ru.storeops.core.identity.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт хранилища пользователей (реализация — infrastructure.persistence). */
public interface UserRepository {

    User save(User user);

    Optional<User> findById(UUID id);

    Optional<User> findByUsername(String username);

    /** Свободен ли логин; exceptId — пользователь, которого не учитывать (при patch). */
    boolean existsByUsername(String username, UUID exceptId);

    /** Свободен ли email; exceptId — пользователь, которого не учитывать (при patch). */
    boolean existsByEmail(String email, UUID exceptId);

    Page<User> search(UserSearchCriteria criteria, Pageable pageable);
}
