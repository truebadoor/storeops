package ru.storeops.core.identity.infrastructure.persistence;

import ru.storeops.core.identity.domain.User;

/** Ручной маппер домен ↔ JPA (агрегат User ↔ app_user/app_user_role). */
final class UserRecordMapper {

    private UserRecordMapper() {
    }

    static void copyToRecord(User user, UserRecord record) {
        record.id(user.id());
        record.username(user.username());
        record.passwordHash(user.passwordHash());
        record.fullName(user.fullName());
        record.email(user.email());
        record.phone(user.phone());
        record.roles(user.roles());
        record.networkId(user.networkId());
        record.storeId(user.storeId());
        record.contractorId(user.contractorId());
        record.isActive(user.isActive());
        record.createdAt(user.createdAt());
        record.updatedAt(user.updatedAt());
    }

    static User toDomain(UserRecord record) {
        return User.reconstitute(
                record.id(),
                record.username(),
                record.passwordHash(),
                record.fullName(),
                record.email(),
                record.phone(),
                record.roles(),
                record.networkId(),
                record.storeId(),
                record.contractorId(),
                record.isActive(),
                record.createdAt(),
                record.updatedAt());
    }
}
