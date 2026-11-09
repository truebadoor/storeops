package ru.storeops.core.identity.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.identity.domain.UserRepository;
import ru.storeops.core.identity.domain.UserSearchCriteria;

/** Адаптер доменного порта {@link UserRepository} на Spring Data / app_user. */
@Repository
@Transactional
public class UserRecordRepository implements UserRepository {

    private final SpringDataUserRepository data;

    public UserRecordRepository(SpringDataUserRepository data) {
        this.data = data;
    }

    @Override
    public User save(User user) {
        var record = data.findById(user.id()).orElseGet(UserRecord::new);
        UserRecordMapper.copyToRecord(user, record);
        return UserRecordMapper.toDomain(data.save(record));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findById(UUID id) {
        return data.findById(id).map(UserRecordMapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findByUsername(String username) {
        return data.findByUsername(username).map(UserRecordMapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByUsername(String username, UUID exceptId) {
        return exceptId == null
                ? data.existsByUsername(username)
                : data.existsByUsernameAndIdNot(username, exceptId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByEmail(String email, UUID exceptId) {
        if (email == null || email.isBlank()) {
            return false;
        }
        return exceptId == null
                ? data.existsByEmailIgnoreCase(email)
                : data.existsByEmailIgnoreCaseAndIdNot(email, exceptId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<User> search(UserSearchCriteria criteria, Pageable pageable) {
        return data.findAll(UserSpecifications.of(criteria), pageable)
                .map(UserRecordMapper::toDomain);
    }
}
