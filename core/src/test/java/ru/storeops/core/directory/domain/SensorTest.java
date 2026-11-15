package ru.storeops.core.directory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class SensorTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID EQUIPMENT_ID = UUID.randomUUID();
    private static final UUID STORE_ID = UUID.randomUUID();

    @Test
    void create_happyPath() {
        var sensor = Sensor.create(UUID.randomUUID(), EQUIPMENT_ID, STORE_ID, "T-1", "TEMPERATURE",
                "°C", new BigDecimal("-30"), new BigDecimal("10"), NOW);

        assertThat(sensor.equipmentId()).isEqualTo(EQUIPMENT_ID);
        assertThat(sensor.storeId()).isEqualTo(STORE_ID);
        assertThat(sensor.kind()).isEqualTo("TEMPERATURE");
        assertThat(sensor.status()).isEqualTo(EntityStatus.ACTIVE);
    }

    @Test
    void create_minAboveMaxViolatesInvariant() {
        assertThatThrownBy(() -> Sensor.create(UUID.randomUUID(), EQUIPMENT_ID, STORE_ID, "T-1",
                "TEMPERATURE", "°C", new BigDecimal("50"), new BigDecimal("10"), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Минимальное");
    }

    @Test
    void create_blankKindViolatesInvariant() {
        assertThatThrownBy(() -> Sensor.create(UUID.randomUUID(), EQUIPMENT_ID, STORE_ID, "T-1",
                " ", null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Тип датчика");
    }

    @Test
    void archive_isIdempotent() {
        var sensor = Sensor.create(UUID.randomUUID(), EQUIPMENT_ID, STORE_ID, "T-1", "TEMPERATURE",
                "°C", null, null, NOW);
        var later = NOW.plusSeconds(60);

        sensor.archive(later);
        sensor.archive(later.plusSeconds(60));

        assertThat(sensor.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(sensor.updatedAt()).isEqualTo(later);
    }
}
