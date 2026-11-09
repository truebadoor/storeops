package ru.storeops.core.identity.infrastructure.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.Role;

/** JPA-модель таблицы app_user (+ app_user_role как коллекция ролей). */
@Entity
@Table(name = "app_user")
public class UserRecord {

    @Id
    private UUID id;

    @Column(name = "username", nullable = false)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "email")
    private String email;

    @Column(name = "phone")
    private String phone;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "app_user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>();

    @Column(name = "network_id")
    private UUID networkId;

    @Column(name = "store_id")
    private UUID storeId;

    @Column(name = "contractor_id")
    private UUID contractorId;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserRecord() {
    }

    // --- getters/setters -------------------------------------------------

    public UUID id() {
        return id;
    }

    public void id(UUID id) {
        this.id = id;
    }

    public String username() {
        return username;
    }

    public void username(String username) {
        this.username = username;
    }

    public String passwordHash() {
        return passwordHash;
    }

    public void passwordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String fullName() {
        return fullName;
    }

    public void fullName(String fullName) {
        this.fullName = fullName;
    }

    public String email() {
        return email;
    }

    public void email(String email) {
        this.email = email;
    }

    public String phone() {
        return phone;
    }

    public void phone(String phone) {
        this.phone = phone;
    }

    public Set<Role> roles() {
        return roles;
    }

    public void roles(Set<Role> roles) {
        this.roles = roles == null ? new HashSet<>() : new HashSet<>(roles);
    }

    public UUID networkId() {
        return networkId;
    }

    public void networkId(UUID networkId) {
        this.networkId = networkId;
    }

    public UUID storeId() {
        return storeId;
    }

    public void storeId(UUID storeId) {
        this.storeId = storeId;
    }

    public UUID contractorId() {
        return contractorId;
    }

    public void contractorId(UUID contractorId) {
        this.contractorId = contractorId;
    }

    public boolean isActive() {
        return isActive;
    }

    public void isActive(boolean active) {
        isActive = active;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public void createdAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public void updatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
