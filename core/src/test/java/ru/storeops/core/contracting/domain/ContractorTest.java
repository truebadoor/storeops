package ru.storeops.core.contracting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class ContractorTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    @Test
    void create_happyPath() {
        var contractor = Contractor.create(UUID.randomUUID(), "ООО «Холод»", "7701234567",
                "+7 495 123-45-67", "info@holod.ru", "Иванов И.И.", NOW);

        assertThat(contractor.name()).isEqualTo("ООО «Холод»");
        assertThat(contractor.inn()).isEqualTo("7701234567");
        assertThat(contractor.status()).isEqualTo(EntityStatus.ACTIVE);
    }

    @Test
    void create_blankNameViolatesInvariant() {
        assertThatThrownBy(() -> Contractor.create(UUID.randomUUID(), " ", null, null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Название");
    }

    @Test
    void create_badInnViolatesInvariant() {
        assertThatThrownBy(() -> Contractor.create(UUID.randomUUID(), "ООО", "12AB", null, null, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("ИНН");
    }

    @Test
    void archive_isIdempotent() {
        var contractor = Contractor.create(UUID.randomUUID(), "ООО «Холод»", null, null, null, null, NOW);
        var later = NOW.plusSeconds(60);

        contractor.archive(later);
        contractor.archive(later.plusSeconds(60));

        assertThat(contractor.status()).isEqualTo(EntityStatus.ARCHIVED);
        assertThat(contractor.updatedAt()).isEqualTo(later);
    }
}
