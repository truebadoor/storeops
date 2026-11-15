package ru.storeops.core.directory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class ServiceZoneTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    @Test
    void create_happyPathTrimsAndNormalizes() {
        var zone = ServiceZone.create(UUID.randomUUID(), "  Москва и МО  ", "  ", NOW);

        assertThat(zone.name()).isEqualTo("Москва и МО");
        assertThat(zone.description()).isNull();
        assertThat(zone.status()).isEqualTo(EntityStatus.ACTIVE);
    }

    @Test
    void create_blankNameViolatesInvariant() {
        assertThatThrownBy(() -> ServiceZone.create(UUID.randomUUID(), " ", null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Название");
    }

    @Test
    void update_changesNameAndDescription() {
        var zone = ServiceZone.create(UUID.randomUUID(), "Юг", null, NOW);

        zone.update("Юг-2", "Краснодарский край", NOW.plusSeconds(10));

        assertThat(zone.name()).isEqualTo("Юг-2");
        assertThat(zone.description()).isEqualTo("Краснодарский край");
        assertThat(zone.updatedAt()).isEqualTo(NOW.plusSeconds(10));
    }

    @Test
    void archive_isIdempotent() {
        var zone = ServiceZone.create(UUID.randomUUID(), "Юг", null, NOW);
        var later = NOW.plusSeconds(60);

        zone.archive(later);
        zone.archive(later.plusSeconds(60));

        assertThat(zone.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(zone.updatedAt()).isEqualTo(later);
    }
}
