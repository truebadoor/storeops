package ru.storeops.core.directory.domain;

/**
 * Жизненный цикл справочных объектов (кроме оборудования, у которого свой статус).
 * Удаления нет — только архивация (system-design v0.3).
 */
public enum EntityStatus {
    ACTIVE,
    ARCHIVED
}
