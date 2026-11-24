package ru.storeops.core.fulfillment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** ChecklistEntry jsonb shape: пункт шаблона (id) или свободный пункт (label) — ровно одно из двух. */
class ChecklistEntryTest {

    @Test
    void toMap_freeItem_labelWithoutId() {
        assertThat(new ChecklistEntry(null, "Замена фильтра", ChecklistAnswer.OK, "По регламенту").toMap())
                .containsOnly(entry("label", "Замена фильтра"), entry("answer", "OK"),
                        entry("comment", "По регламенту"));
    }

    @Test
    void toMap_templateItem_idWithoutLabel() {
        assertThat(new ChecklistEntry("c1", null, ChecklistAnswer.NA, null).toMap())
                .containsOnly(entry("id", "c1"), entry("answer", "NA"));
    }

    @Test
    void fromMap_roundTrip_keepsShape() {
        assertThat(ChecklistEntry.fromMap(Map.of("label", "Замена фильтра", "answer", "FAIL")))
                .isEqualTo(new ChecklistEntry(null, "Замена фильтра", ChecklistAnswer.FAIL, null));
        assertThat(ChecklistEntry.fromMap(Map.of("id", "c1", "answer", "NA")))
                .isEqualTo(new ChecklistEntry("c1", null, ChecklistAnswer.NA, null));
    }
}
