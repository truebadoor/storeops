package ru.storeops.core.ops.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Инварианты агрегата PmPlan. */
class PmPlanDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private PmPlan plan() {
        return PmPlan.create(UUID.randomUUID(), UUID.randomUUID(), "ППР холодильники",
                PmPlanKind.MONTHLY, "REFRIGERATION", "описание", 2, UUID.randomUUID(),
                List.of(Map.of("id", "1", "question", "Температура в норме?")),
                NOW, UUID.randomUUID(), NOW);
    }

    @Test
    void create_setsDefaultsAndChecklist() {
        PmPlan plan = plan();

        assertThat(plan.isActive()).isTrue();
        assertThat(plan.durationHours()).isEqualTo(2);
        assertThat(plan.checklistTemplate()).hasSize(1);
    }

    @Test
    void create_nonPositiveDurationViolates() {
        assertThatThrownBy(() -> PmPlan.create(UUID.randomUUID(), UUID.randomUUID(), "x",
                PmPlanKind.CUSTOM, null, null, 0, null, List.of(), null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void update_changesFields() {
        PmPlan plan = plan();

        plan.update("обновлённый", PmPlanKind.QUARTERLY, null, null, 4, null,
                List.of(), null, NOW.plus(java.time.Duration.ofMinutes(1)));

        assertThat(plan.name()).isEqualTo("обновлённый");
        assertThat(plan.kind()).isEqualTo(PmPlanKind.QUARTERLY);
        assertThat(plan.durationHours()).isEqualTo(4);
        assertThat(plan.isActive()).isTrue();
    }

    @Test
    void archive_deactivates() {
        PmPlan plan = plan();

        plan.archive(NOW);

        assertThat(plan.isActive()).isFalse();
    }

    @Test
    void advanceNextDueAt_shiftsByKind() {
        PmPlan plan = plan();
        assertThat(plan.kind()).isEqualTo(PmPlanKind.MONTHLY);

        plan.advanceNextDueAt(NOW);

        assertThat(plan.nextDueAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
    }
}
