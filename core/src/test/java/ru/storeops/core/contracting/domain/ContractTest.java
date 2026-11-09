package ru.storeops.core.contracting.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

class ContractTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID CONTRACTOR_ID = UUID.randomUUID();
    private static final UUID NETWORK_ID = UUID.randomUUID();
    private static final UUID ZONE_1 = UUID.randomUUID();
    private static final UUID ZONE_2 = UUID.randomUUID();

    private Contract draftContract() {
        return Contract.create(UUID.randomUUID(), CONTRACTOR_ID, NETWORK_ID, "Д-2026/01",
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"), NOW);
    }

    @Test
    void create_startsAsDraftWithoutZones() {
        var contract = draftContract();

        assertThat(contract.status()).isEqualTo(ContractStatus.DRAFT);
        assertThat(contract.zoneIds()).isEmpty();
        assertThat(contract.contractorId()).isEqualTo(CONTRACTOR_ID);
        assertThat(contract.networkId()).isEqualTo(NETWORK_ID);
    }

    @Test
    void create_validUntilBeforeValidFromViolatesInvariant() {
        assertThatThrownBy(() -> Contract.create(UUID.randomUUID(), CONTRACTOR_ID, NETWORK_ID, "Д-1",
                LocalDate.parse("2026-06-01"), LocalDate.parse("2026-01-01"), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("окончания");
    }

    @Test
    void activate_requiresAtLeastOneZone() {
        var contract = draftContract();

        assertThatThrownBy(() -> contract.activate(NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("хотя бы одну зону");
        assertThat(contract.status()).isEqualTo(ContractStatus.DRAFT);
    }

    @Test
    void activate_fromDraftWithZonesSucceeds() {
        var contract = draftContract();
        contract.replaceZones(Set.of(ZONE_1, ZONE_2), NOW);
        var later = NOW.plusSeconds(120);

        contract.activate(later);

        assertThat(contract.status()).isEqualTo(ContractStatus.ACTIVE);
        assertThat(contract.isActive()).isTrue();
        assertThat(contract.zoneIds()).containsExactlyInAnyOrder(ZONE_1, ZONE_2);
        assertThat(contract.updatedAt()).isEqualTo(later);
    }

    @Test
    void activate_twiceConflicts() {
        var contract = draftContract();
        contract.replaceZones(Set.of(ZONE_1), NOW);
        contract.activate(NOW);

        assertThatThrownBy(() -> contract.activate(NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("DRAFT");
    }

    @Test
    void terminate_fromActiveSucceeds() {
        var contract = draftContract();
        contract.replaceZones(Set.of(ZONE_1), NOW);
        contract.activate(NOW);

        contract.terminate(NOW.plusSeconds(30));

        assertThat(contract.status()).isEqualTo(ContractStatus.TERMINATED);
    }

    @Test
    void terminate_isIdempotent() {
        var contract = draftContract();
        var t1 = NOW.plusSeconds(30);
        contract.terminate(t1);
        contract.terminate(t1.plusSeconds(60));

        assertThat(contract.status()).isEqualTo(ContractStatus.TERMINATED);
        assertThat(contract.updatedAt()).isEqualTo(t1);
    }

    @Test
    void update_terminatedContractIsImmutable() {
        var contract = draftContract();
        contract.terminate(NOW);

        assertThatThrownBy(() -> contract.update("Д-2", LocalDate.parse("2026-02-01"),
                LocalDate.parse("2027-02-01"), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Расторгнутый");
    }

    @Test
    void replaceZones_onTerminatedContractConflicts() {
        var contract = draftContract();
        contract.terminate(NOW);

        assertThatThrownBy(() -> contract.replaceZones(Set.of(ZONE_1), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Расторгнутый");
    }
}
