package ru.storeops.core.fulfillment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Visit domain: geofence on check-in, checklist validation, completion invariants. */
class VisitTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID WO_ID = UUID.randomUUID();
    private static final UUID TECH_ID = UUID.randomUUID();
    private static final double STORE_LAT = 55.751000;
    private static final double STORE_LON = 37.618000;

    @Test
    void checkIn_withinRadius_geofenceOkTrue() {
        Visit visit = Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, "op-1",
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT + 0.0001, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW);

        assertThat(visit.geofenceOk()).isTrue();
        assertThat(visit.distanceM()).isNotNull().isLessThanOrEqualTo(300);
        assertThat(visit.status()).isEqualTo(VisitStatus.IN_PROGRESS);
        assertThat(visit.checkinAt()).isEqualTo(NOW);
        assertThat(visit.checkoutAt()).isNull();
    }

    @Test
    void checkIn_outsideRadius_createsVisitWithGeofenceOkFalse_notBlocking() {
        Visit visit = Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT + 0.05, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW);

        assertThat(visit.geofenceOk()).isFalse();
        assertThat(visit.distanceM()).isGreaterThan(300);
        assertThat(visit.status()).isEqualTo(VisitStatus.IN_PROGRESS); // визит создан, не блокирует
    }

    @Test
    void checkIn_storeWithoutCoordinates_geofenceOkFalseNullDistance() {
        Visit visit = Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT, STORE_LON, new Visit.GeoPoint(null, null), 300, NOW);

        assertThat(visit.geofenceOk()).isFalse();
        assertThat(visit.distanceM()).isNull();
    }

    @Test
    void checkIn_invalidCoordinates_rejected() {
        assertThatThrownBy(() -> Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                95.0, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT, 181.0, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checkIn_storesCoordinateSource() {
        Visit manual = Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, "op-m",
                ru.storeops.core.fulfillment.domain.CoordinateSource.MANUAL,
                STORE_LAT + 0.0001, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW);
        assertThat(manual.coordinateSource()).isEqualTo(ru.storeops.core.fulfillment.domain.CoordinateSource.MANUAL);
        assertThat(newVisit().coordinateSource()).isEqualTo(ru.storeops.core.fulfillment.domain.CoordinateSource.GPS);
    }

    @Test
    void saveChecklist_freeItems_storesLabelWithoutId() {
        Visit visit = newVisit();
        visit.saveChecklist(List.of(
                new ChecklistEntry(null, "Замена фильтра", ChecklistAnswer.OK, null),
                new ChecklistEntry(null, "Проверка температуры", ChecklistAnswer.FAIL, "Требует замены")), null);

        assertThat(visit.checklistResult()).hasSize(2);
        assertThat(visit.checklistResult().getFirst().answer()).isEqualTo(ChecklistAnswer.OK);
        assertThat(visit.checklistResult().getFirst().label()).isEqualTo("Замена фильтра");
        assertThat(visit.checklistResult().getFirst().id()).isNull();
    }

    @Test
    void saveChecklist_empty_rejected() {
        Visit visit = newVisit();
        assertThatThrownBy(() -> visit.saveChecklist(List.of(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("пустым");
    }

    @Test
    void saveChecklist_templateMustBeFullyAnswered() {
        Visit visit = newVisit();
        List<Map<String, Object>> template = List.of(
                Map.of("id", "c1", "question", "Вопрос 1"),
                Map.of("id", "c2", "question", "Вопрос 2"));

        assertThatThrownBy(() -> visit.saveChecklist(
                List.of(new ChecklistEntry("c1", null, ChecklistAnswer.OK, null)), template))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("c2");

        // полное покрытие — ок
        visit.saveChecklist(List.of(
                new ChecklistEntry("c1", null, ChecklistAnswer.OK, null),
                new ChecklistEntry("c2", null, ChecklistAnswer.NA, null)), template);
        assertThat(visit.checklistResult()).hasSize(2);
    }

    @Test
    void saveChecklist_unknownIdsRejected() {
        Visit visit = newVisit();
        List<Map<String, Object>> template = List.of(Map.of("id", "c1", "question", "Вопрос 1"));

        assertThatThrownBy(() -> visit.saveChecklist(
                List.of(new ChecklistEntry("c99", null, ChecklistAnswer.OK, null)), template))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("вне шаблона");
    }

    @Test
    void saveChecklist_duplicateTemplateIdsRejected() {
        Visit visit = newVisit();
        List<Map<String, Object>> template = List.of(Map.of("id", "c1"));

        assertThatThrownBy(() -> visit.saveChecklist(List.of(
                new ChecklistEntry("c1", null, ChecklistAnswer.OK, null),
                new ChecklistEntry("c1", null, ChecklistAnswer.FAIL, null)), template))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Дублирующийся");
    }

    @Test
    void saveChecklist_freeItems_sameLabelAllowed() {
        // подпись свободного пункта — не ключ: одинаковый текст с разными комментариями валиден
        Visit visit = newVisit();
        visit.saveChecklist(List.of(
                new ChecklistEntry(null, "Проверка двери", ChecklistAnswer.FAIL, "левая"),
                new ChecklistEntry(null, "Проверка двери", ChecklistAnswer.FAIL, "правая")), null);

        assertThat(visit.checklistResult()).hasSize(2);
    }

    @Test
    void saveChecklist_freeItem_requiresLabel() {
        Visit visit = newVisit();

        for (String noLabel : java.util.Arrays.asList(null, "", "   ")) {
            List<ChecklistEntry> entries = List.of(new ChecklistEntry(null, noLabel, ChecklistAnswer.OK, null));

            assertThatThrownBy(() -> visit.saveChecklist(entries, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("текст");
            // та же проверка в submit-гейте — по уже сохранённому результату
            assertThat(Visit.checklistProblems(entries, null)).anyMatch(problem -> problem.contains("текст"));
        }
    }

    @Test
    void saveChecklist_freeItem_withId_rejected() {
        Visit visit = newVisit();
        List<ChecklistEntry> entries =
                List.of(new ChecklistEntry("a1b2c3", "Замена фильтра", ChecklistAnswer.OK, null));

        assertThatThrownBy(() -> visit.saveChecklist(entries, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id");
        assertThat(Visit.checklistProblems(entries, null)).anyMatch(problem -> problem.contains("id"));
    }

    @Test
    void saveChecklist_templateItem_withLabel_rejected() {
        Visit visit = newVisit();
        List<Map<String, Object>> template = List.of(Map.of("id", "c1"));
        List<ChecklistEntry> entries =
                List.of(new ChecklistEntry("c1", "Своя подпись", ChecklistAnswer.OK, null));

        assertThatThrownBy(() -> visit.saveChecklist(entries, template))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("label");
        assertThat(Visit.checklistProblems(entries, template)).anyMatch(problem -> problem.contains("label"));
    }

    @Test
    void checklistProblems_missingAnswer_namesFreeItemByLabel() {
        assertThat(Visit.checklistProblems(
                List.of(new ChecklistEntry(null, "Замена фильтра", null, null)), null))
                .anyMatch(problem -> problem.contains("Замена фильтра"));
    }

    @Test
    void saveChecklist_afterCompletion_conflict() {
        Visit visit = newVisit();
        visit.saveChecklist(List.of(new ChecklistEntry(null, "Замена фильтра", ChecklistAnswer.OK, null)), null);
        visit.complete(NOW.plusSeconds(3600));

        assertThatThrownBy(() -> visit.saveChecklist(
                List.of(new ChecklistEntry(null, "Замена фильтра", ChecklistAnswer.FAIL, null)), null))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void checklistProblems_reportsAllIssuesForSubmitGate() {
        // без чек-листа
        assertThat(Visit.checklistProblems(null, null)).isNotEmpty();

        // с шаблоном и частичным ответом — две проблемы (фото/чек-лист собираются в сервисе)
        List<Map<String, Object>> template = List.of(
                Map.of("id", "c1"), Map.of("id", "c2"));
        List<String> problems = Visit.checklistProblems(
                List.of(new ChecklistEntry("c1", null, ChecklistAnswer.OK, null)), template);
        assertThat(problems).hasSize(1);
        assertThat(problems.getFirst()).contains("c2");
    }

    @Test
    void complete_setsCompletedStatusAndCheckoutTime() {
        Visit visit = newVisit();
        Instant checkout = NOW.plusSeconds(7200);

        visit.complete(checkout);

        assertThat(visit.status()).isEqualTo(VisitStatus.COMPLETED);
        assertThat(visit.checkoutAt()).isEqualTo(checkout);
    }

    @Test
    void complete_twice_conflict() {
        Visit visit = newVisit();
        visit.complete(NOW.plusSeconds(7200));

        assertThatThrownBy(() -> visit.complete(NOW.plusSeconds(9000)))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    private Visit newVisit() {
        return Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW);
    }
}
