package ru.storeops.core.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Формы числительных в сообщениях доменных правил (issue #134). */
class RussianPluralTest {

    @Test
    void count_formsForOneFewMany() {
        assertThat(RussianPlural.count(1, "договор", "договора", "договоров"))
                .isEqualTo("1 договор");
        assertThat(RussianPlural.count(2, "договор", "договора", "договоров"))
                .isEqualTo("2 договора");
        assertThat(RussianPlural.count(5, "договор", "договора", "договоров"))
                .isEqualTo("5 договоров");
        assertThat(RussianPlural.count(0, "договор", "договора", "договоров"))
                .isEqualTo("0 договоров");
    }

    @Test
    void count_teensAlwaysMany() {
        for (long n : new long[] {11, 12, 13, 14}) {
            assertThat(RussianPlural.count(n, "договор", "договора", "договоров"))
                    .isEqualTo(n + " договоров");
        }
    }

    @Test
    void count_moduloDecades() {
        assertThat(RussianPlural.count(21, "договор", "договора", "договоров"))
                .isEqualTo("21 договор");
        assertThat(RussianPlural.count(22, "договор", "договора", "договоров"))
                .isEqualTo("22 договора");
        assertThat(RussianPlural.count(25, "договор", "договора", "договоров"))
                .isEqualTo("25 договоров");
        assertThat(RussianPlural.count(101, "договор", "договора", "договоров"))
                .isEqualTo("101 договор");
        assertThat(RussianPlural.count(111, "договор", "договора", "договоров"))
                .isEqualTo("111 договоров");
    }

    @Test
    void count_wordsOfContractMessages() {
        assertThat(RussianPlural.count(1, "незавершённый договор", "незавершённых договора",
                "незавершённых договоров"))
                .isEqualTo("1 незавершённый договор");
        assertThat(RussianPlural.count(2, "незавершённый договор", "незавершённых договора",
                "незавершённых договоров"))
                .isEqualTo("2 незавершённых договора");
        assertThat(RussianPlural.count(1, "активный магазин", "активных магазина",
                "активных магазинов"))
                .isEqualTo("1 активный магазин");
        assertThat(RussianPlural.count(4, "активный магазин", "активных магазина",
                "активных магазинов"))
                .isEqualTo("4 активных магазина");
    }
}
