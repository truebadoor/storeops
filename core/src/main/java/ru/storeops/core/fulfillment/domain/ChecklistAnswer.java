package ru.storeops.core.fulfillment.domain;

import java.util.Locale;

/** Answer of a checklist item (visit.checklist_result jsonb). */
public enum ChecklistAnswer {
    OK,
    FAIL,
    NA;

    /** Parses the raw request value with a human-readable message (maps to 400). */
    public static ChecklistAnswer parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Ответ чек-листа обязателен (OK | FAIL | NA)");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Недопустимый ответ чек-листа: %s (допустимо OK | FAIL | NA)".formatted(value));
        }
    }
}
