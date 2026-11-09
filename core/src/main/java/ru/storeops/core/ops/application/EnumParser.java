package ru.storeops.core.ops.application;

/** Разбор enum-строк запросов: некорректное значение → 400 (IllegalArgumentException). */
public final class EnumParser {

    private EnumParser() {
    }

    public static <T extends Enum<T>> T parse(Class<T> type, String value, String field) {
        if (value == null) {
            throw new IllegalArgumentException("%s: значение не задано".formatted(field));
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("%s: недопустимое значение '%s'".formatted(field, value));
        }
    }
}
