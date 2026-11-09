package ru.storeops.core.directory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class NetworkTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    @Test
    void create_happyPath() {
        var network = Network.create(UUID.randomUUID(), "net-1", "Сеть №1", NOW);

        assertThat(network.id()).isNotNull();
        assertThat(network.code()).isEqualTo("net-1");
        assertThat(network.name()).isEqualTo("Сеть №1");
        assertThat(network.status()).isEqualTo(EntityStatus.ACTIVE);
        assertThat(network.createdAt()).isEqualTo(NOW);
        assertThat(network.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void create_blankCodeViolatesInvariant() {
        assertThatThrownBy(() -> Network.create(UUID.randomUUID(), "  ", "Сеть", NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Код сети");
    }

    @Test
    void create_blankNameViolatesInvariant() {
        assertThatThrownBy(() -> Network.create(UUID.randomUUID(), "net-1", null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Название");
    }

    @Test
    void rename_updatesFieldsAndTimestamp() {
        var network = Network.create(UUID.randomUUID(), "net-1", "Сеть", NOW);

        network.rename("net-2", "Сеть новая", NOW.plusSeconds(60));

        assertThat(network.code()).isEqualTo("net-2");
        assertThat(network.name()).isEqualTo("Сеть новая");
        assertThat(network.updatedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void archive_isIdempotent() {
        var network = Network.create(UUID.randomUUID(), "net-1", "Сеть", NOW);
        var later = NOW.plusSeconds(120);

        network.archive(later);
        network.archive(later.plusSeconds(60));

        assertThat(network.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(network.updatedAt()).isEqualTo(later);
    }
}
