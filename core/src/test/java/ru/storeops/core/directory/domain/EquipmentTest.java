package ru.storeops.core.directory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class EquipmentTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID STORE_ID = UUID.randomUUID();

    @Test
    void create_happyPath() {
        var equipment = Equipment.create(UUID.randomUUID(), STORE_ID, "EQ-001", "Ларь морозильный",
                EquipmentKind.REFRIGERATION, "Polair MM105", "SN-123", "QR-ABC",
                LocalDate.parse("2025-01-15"), LocalDate.parse("2028-01-15"), NOW);

        assertThat(equipment.storeId()).isEqualTo(STORE_ID);
        assertThat(equipment.kind()).isEqualTo(EquipmentKind.REFRIGERATION);
        assertThat(equipment.qrCode()).isEqualTo("QR-ABC");
        assertThat(equipment.status()).isEqualTo(EquipmentStatus.ACTIVE);
    }

    @Test
    void create_withoutKindViolatesInvariant() {
        assertThatThrownBy(() -> Equipment.create(UUID.randomUUID(), STORE_ID, "EQ-001", "Ларь",
                null, null, null, null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Тип оборудования");
    }

    @Test
    void create_warrantyBeforeInstallationViolatesInvariant() {
        assertThatThrownBy(() -> Equipment.create(UUID.randomUUID(), STORE_ID, "EQ-001", "Ларь",
                EquipmentKind.REFRIGERATION, null, null, null,
                LocalDate.parse("2025-01-15"), LocalDate.parse("2024-01-15"), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Гарантия");
    }

    @Test
    void archive_isIdempotent() {
        var equipment = Equipment.create(UUID.randomUUID(), STORE_ID, "EQ-001", "Ларь",
                EquipmentKind.REFRIGERATION, null, null, null, null, null, NOW);
        var later = NOW.plusSeconds(60);

        equipment.archive(later);
        equipment.archive(later.plusSeconds(60));

        assertThat(equipment.status()).isEqualTo(EquipmentStatus.ARCHIVED);
        assertThat(equipment.updatedAt()).isEqualTo(later);
    }
}
