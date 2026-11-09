package ru.storeops.core.directory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class StoreTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID NETWORK_ID = UUID.randomUUID();
    private static final UUID ZONE_ID = UUID.randomUUID();

    @Test
    void create_happyPathWithDefaults() {
        var store = Store.create(UUID.randomUUID(), NETWORK_ID, ZONE_ID, "S-001", "Магазин Центральный",
                "ул. Ленина, 1", new BigDecimal("55.751244"), new BigDecimal("37.618423"), null, NOW);

        assertThat(store.networkId()).isEqualTo(NETWORK_ID);
        assertThat(store.serviceZoneId()).isEqualTo(ZONE_ID);
        assertThat(store.timezone()).isEqualTo("Europe/Moscow");
        assertThat(store.status()).isEqualTo(EntityStatus.ACTIVE);
        assertThat(store.address()).isEqualTo("ул. Ленина, 1");
    }

    @Test
    void create_withoutNetworkViolatesInvariant() {
        assertThatThrownBy(() -> Store.create(UUID.randomUUID(), null, null, "S-001", "Магазин", null,
                null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("сети");
    }

    @Test
    void create_blankCodeViolatesInvariant() {
        assertThatThrownBy(() -> Store.create(UUID.randomUUID(), NETWORK_ID, null, "", "Магазин", null,
                null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Код магазина");
    }

    @Test
    void update_movesStoreToAnotherZone() {
        var store = Store.create(UUID.randomUUID(), NETWORK_ID, ZONE_ID, "S-001", "Магазин", null,
                null, null, null, NOW);
        var otherZone = UUID.randomUUID();

        store.update(NETWORK_ID, otherZone, "S-001", "Магазин 2", "новый адрес",
                null, null, "Asia/Yekaterinburg", NOW.plusSeconds(30));

        assertThat(store.serviceZoneId()).isEqualTo(otherZone);
        assertThat(store.name()).isEqualTo("Магазин 2");
        assertThat(store.timezone()).isEqualTo("Asia/Yekaterinburg");
        assertThat(store.updatedAt()).isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    void archive_isIdempotent() {
        var store = Store.create(UUID.randomUUID(), NETWORK_ID, null, "S-001", "Магазин", null,
                null, null, null, NOW);
        var later = NOW.plusSeconds(120);

        store.archive(later);
        store.archive(later.plusSeconds(60));

        assertThat(store.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(store.updatedAt()).isEqualTo(later);
    }
}
