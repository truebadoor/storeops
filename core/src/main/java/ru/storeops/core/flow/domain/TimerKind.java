package ru.storeops.core.flow.domain;

import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Тип SLA-таймера (CHECK в БД: 'REACTION', 'ARRIVAL', 'RESOLUTION'). */
public enum TimerKind {
    REACTION,
    ARRIVAL,
    RESOLUTION;

    public static TimerKind of(String name) {
        if (name == null) {
            throw new DomainRuleViolationException("Тип SLA-таймера не задан");
        }
        try {
            return TimerKind.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new DomainRuleViolationException("Неизвестный тип SLA-таймера: " + name);
        }
    }

    /** Как {@link #of(String)}, но null/неизвестное → null (для необязательных текстов). */
    public static TimerKind ofOrNull(String name) {
        if (name == null) {
            return null;
        }
        try {
            return TimerKind.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Название по-русски для текстов уведомлений. */
    public String ruName() {
        return switch (this) {
            case REACTION -> "реакция";
            case ARRIVAL -> "прибытие";
            case RESOLUTION -> "устранение";
        };
    }
}
