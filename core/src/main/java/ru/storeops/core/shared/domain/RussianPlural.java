package ru.storeops.core.shared.domain;

/**
 * Формы числительных для сообщений доменных правил: счётчик после существительного
 * («1 незавершённый договор», «2 незавершённых договора»). Русская плюрализация:
 * одна форма для 1 (и 21, 31…), вторая для 2–4 (и 22–24…), третья для 0 и 5–20
 * (и 25–30…); 11–14 — исключение, всегда третья форма.
 *
 * <p>Чистые функции без зависимостей — хост для текстов доменных исключений
 * (issue #134).
 */
public final class RussianPlural {

    private RussianPlural() {
    }

    /**
     * Словосочтание «счётчик + существительное» в правильной форме.
     *
     * @param count     количество (≥ 0)
     * @param one       форма для 1 («договор»)
     * @param few       форма для 2–4 («договора»)
     * @param many      форма для 0, 5–20, 11–14 («договоров»)
     */
    public static String count(long count, String one, String few, String many) {
        long abs = Math.abs(count);
        long mod100 = abs % 100;
        long mod10 = abs % 10;
        String form = (mod100 >= 11 && mod100 <= 14) ? many
                : (mod10 == 1) ? one
                : (mod10 >= 2 && mod10 <= 4) ? few
                : many;
        return count + " " + form;
    }
}
