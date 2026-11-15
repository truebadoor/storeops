package ru.storeops.core.contracting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class SlaPolicyTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    @Test
    void create_happyPath() {
        var policy = SlaPolicy.create(UUID.randomUUID(), "SLA-CRIT", "Критичный", Priority.CRITICAL,
                15, 60, 240, Map.of("from", "08:00"), NOW);

        assertThat(policy.code()).isEqualTo("SLA-CRIT");
        assertThat(policy.priority()).isEqualTo(Priority.CRITICAL);
        assertThat(policy.reactionMinutes()).isEqualTo(15);
        assertThat(policy.workingHours()).containsEntry("from", "08:00");
    }

    @Test
    void create_zeroReactionMinutesViolatesInvariant() {
        assertThatThrownBy(() -> SlaPolicy.create(UUID.randomUUID(), "SLA", "Политика", Priority.HIGH,
                0, 60, 240, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("reaction_minutes");
    }

    @Test
    void create_zeroArrivalMinutesViolatesInvariant() {
        assertThatThrownBy(() -> SlaPolicy.create(UUID.randomUUID(), "SLA", "Политика", Priority.HIGH,
                15, 0, 240, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("arrival_minutes");
    }

    @Test
    void create_negativeResolutionMinutesViolatesInvariant() {
        assertThatThrownBy(() -> SlaPolicy.create(UUID.randomUUID(), "SLA", "Политика", Priority.HIGH,
                15, 60, -5, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("resolution_minutes");
    }

    @Test
    void update_changesNorms() {
        var policy = SlaPolicy.create(UUID.randomUUID(), "SLA", "Политика", Priority.MEDIUM,
                60, 120, 480, null, NOW);

        policy.update("SLA2", "Политика 2", Priority.HIGH, 30, 90, 360, Map.of(), NOW.plusSeconds(10));

        assertThat(policy.code()).isEqualTo("SLA2");
        assertThat(policy.priority()).isEqualTo(Priority.HIGH);
        assertThat(policy.reactionMinutes()).isEqualTo(30);
        assertThat(policy.updatedAt()).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    void archive_isIdempotent() {
        var policy = SlaPolicy.create(UUID.randomUUID(), "SLA", "Политика", Priority.HIGH,
                15, 60, 240, null, NOW);
        var later = NOW.plusSeconds(60);

        policy.archive(later);
        policy.archive(later.plusSeconds(60));

        assertThat(policy.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(policy.updatedAt()).isEqualTo(later);
    }
}
