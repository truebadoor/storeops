package ru.storeops.core.shared.domain;

/**
 * System roles (system-design, раздел 7). RBAC vocabulary shared across contexts.
 */
public enum Role {
    /** Диспетчер. */
    DISPATCHER,
    /** Руководитель эксплуатации. */
    OPERATIONS_HEAD,
    /** Менеджер сети. */
    NETWORK_MANAGER,
    /** Директор магазина. */
    STORE_DIRECTOR,
    /** Подрядчик (менеджер). */
    CONTRACTOR_MANAGER,
    /** Техник подрядчика. */
    TECHNICIAN,
    /** Системный администратор. */
    ADMIN
}
