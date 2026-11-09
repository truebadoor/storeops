package ru.storeops.core.identity.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.Role;

/**
 * Агрегат «Пользователь». Инварианты:
 * <ul>
 *   <li>минимум одна роль;</li>
 *   <li>CONTRACTOR_MANAGER / TECHNICIAN обязан быть привязан к подрядчику (contractorId);</li>
 *   <li>STORE_DIRECTOR обязан быть привязан к магазину (storeId);</li>
 *   <li>NETWORK_MANAGER обязан быть привязан к сети (networkId).</li>
 * </ul>
 * Нарушение инварианта → {@link DomainRuleViolationException} (HTTP 409).
 *
 * <p>События: {@code user.created} при регистрации, {@code user.updated} при любом
 * изменении профиля/ролей/скоупа/пароля/активности (payload содержит actorUserId,
 * когда действие выполняет аутентифицированный пользователь).
 */
public class User extends AggregateRoot {

    private UUID id;
    private String username;
    private String passwordHash;
    private String fullName;
    private String email;
    private String phone;
    private Set<Role> roles;
    private UUID networkId;
    private UUID storeId;
    private UUID contractorId;
    private boolean isActive;
    private Instant createdAt;
    private Instant updatedAt;

    private User() {
    }

    /** Регистрация нового пользователя (use case «создать пользователя»). */
    public static User register(UUID id, String username, String passwordHash, String fullName,
                                String email, String phone, Set<Role> roles,
                                UUID networkId, UUID storeId, UUID contractorId, Instant now) {
        User user = new User();
        if (id == null) {
            throw new DomainRuleViolationException("id пользователя обязателен");
        }
        user.id = id;
        user.username = require(username, "Логин обязателен");
        user.passwordHash = require(passwordHash, "Хеш пароля обязателен");
        user.fullName = require(fullName, "ФИО обязательно");
        user.email = blankToNull(email);
        user.phone = blankToNull(phone);
        user.roles = roles == null ? Set.of() : Set.copyOf(roles);
        user.networkId = networkId;
        user.storeId = storeId;
        user.contractorId = contractorId;
        user.isActive = true;
        user.createdAt = now;
        user.updatedAt = now;
        user.validateInvariants();
        user.registerEvent(new DomainEvent(UUID.randomUUID(), now, "user", user.id, "user.created",
                basePayload(user)));
        return user;
    }

    /** Восстановление агрегата из БД (без событий). */
    public static User reconstitute(UUID id, String username, String passwordHash, String fullName,
                                    String email, String phone, Set<Role> roles,
                                    UUID networkId, UUID storeId, UUID contractorId,
                                    boolean isActive, Instant createdAt, Instant updatedAt) {
        User user = new User();
        user.id = id;
        user.username = username;
        user.passwordHash = passwordHash;
        user.fullName = fullName;
        user.email = email;
        user.phone = phone;
        user.roles = roles == null ? Set.of() : Set.copyOf(roles);
        user.networkId = networkId;
        user.storeId = storeId;
        user.contractorId = contractorId;
        user.isActive = isActive;
        user.createdAt = createdAt;
        user.updatedAt = updatedAt;
        return user;
    }

    /** Частичное обновление профиля: null = поле не меняется; без изменений — без события. */
    public void updateProfile(String fullName, String email, String phone, Instant now) {
        boolean changed = false;
        if (fullName != null && !fullName.isBlank() && !fullName.equals(this.fullName)) {
            this.fullName = fullName;
            changed = true;
        }
        String newEmail = email == null ? null : blankToNull(email);
        if (newEmail != null && !newEmail.equals(this.email)) {
            this.email = newEmail;
            changed = true;
        }
        String newPhone = phone == null ? null : blankToNull(phone);
        if (newPhone != null && !newPhone.equals(this.phone)) {
            this.phone = newPhone;
            changed = true;
        }
        if (changed) {
            touch(now);
        }
    }

    /** Замена набора ролей целиком; инварианты скоупа проверяются заново. */
    public void assignRoles(Set<Role> newRoles, Instant now) {
        this.roles = newRoles == null ? Set.of() : Set.copyOf(newRoles);
        validateInvariants();
        touch(now);
    }

    /** Изменение скоупа (null = поле не меняется); инварианты проверяются заново; без изменений — без события. */
    public void changeScope(UUID networkId, UUID storeId, UUID contractorId, Instant now) {
        boolean changed = false;
        if (networkId != null && !networkId.equals(this.networkId)) {
            this.networkId = networkId;
            changed = true;
        }
        if (storeId != null && !storeId.equals(this.storeId)) {
            this.storeId = storeId;
            changed = true;
        }
        if (contractorId != null && !contractorId.equals(this.contractorId)) {
            this.contractorId = contractorId;
            changed = true;
        }
        if (changed) {
            validateInvariants();
            touch(now);
        }
    }

    /** Смена пароля: принимает готовый хеш (шифрование — на входном порту PasswordHasher). */
    public void changePassword(String newPasswordHash, Instant now) {
        this.passwordHash = require(newPasswordHash, "Хеш пароля обязателен");
        touch(now);
    }

    public void deactivate(Instant now) {
        if (this.isActive) {
            this.isActive = false;
            touch(now);
        }
    }

    public void activate(Instant now) {
        if (!this.isActive) {
            this.isActive = true;
            touch(now);
        }
    }

    /** Principal для выпуска токена (claims JWT) — shared-словарь identity. */
    public CurrentUser toCurrentUser() {
        return new CurrentUser(id, username, fullName, roles, networkId, storeId, contractorId);
    }

    public UUID id() {
        return id;
    }

    public String username() {
        return username;
    }

    public String passwordHash() {
        return passwordHash;
    }

    public String fullName() {
        return fullName;
    }

    public String email() {
        return email;
    }

    public String phone() {
        return phone;
    }

    public Set<Role> roles() {
        return roles;
    }

    public UUID networkId() {
        return networkId;
    }

    public UUID storeId() {
        return storeId;
    }

    public UUID contractorId() {
        return contractorId;
    }

    public boolean isActive() {
        return isActive;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    private void touch(Instant now) {
        this.updatedAt = now;
        registerEvent(new DomainEvent(UUID.randomUUID(), now, "user", this.id, "user.updated",
                basePayload(this)));
    }

    private void validateInvariants() {
        if (roles.isEmpty()) {
            throw new DomainRuleViolationException("У пользователя должна быть минимум одна роль");
        }
        if ((roles.contains(Role.CONTRACTOR_MANAGER) || roles.contains(Role.TECHNICIAN))
                && contractorId == null) {
            throw new DomainRuleViolationException(
                    "Роль CONTRACTOR_MANAGER/TECHNICIAN требует привязки к подрядчику (contractorId)");
        }
        if (roles.contains(Role.STORE_DIRECTOR) && storeId == null) {
            throw new DomainRuleViolationException(
                    "Роль STORE_DIRECTOR требует привязки к магазину (storeId)");
        }
        if (roles.contains(Role.NETWORK_MANAGER) && networkId == null) {
            throw new DomainRuleViolationException(
                    "Роль NETWORK_MANAGER требует привязки к сети (networkId)");
        }
    }

    private static java.util.Map<String, Object> basePayload(User user) {
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("username", user.username);
        payload.put("roles", user.roles.stream().map(Enum::name).sorted().toList());
        payload.put("isActive", user.isActive);
        if (user.networkId != null) {
            payload.put("networkId", user.networkId.toString());
        }
        return payload;
    }

    private static String require(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new DomainRuleViolationException(message);
        }
        return value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
