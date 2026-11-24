package ru.storeops.core.fulfillment.domain;

import java.util.Locale;

/** Source of the check-in coordinates (visit.coordinate_source): GPS fix or entered by the
 *  technician by hand (#180) — честный маркер для отчётов и споров с подрядчиком. */
public enum CoordinateSource {
    GPS,
    MANUAL;

    /** Parses the raw request value with a human-readable message (maps to 400). */
    public static CoordinateSource parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Источник координат обязателен (GPS | MANUAL)");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Недопустимый источник координат: %s (допустимо GPS | MANUAL)".formatted(value));
        }
    }
}
