package ru.storeops.core.contracting.domain;

/**
 * Жизненный цикл справочных объектов договорного блока (локальный словарь контекста
 * contracting; удалений нет — только архивация).
 */
public enum EntityStatus {
    ACTIVE,
    ARCHIVED
}
