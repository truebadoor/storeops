package ru.storeops.core.fulfillment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Act domain: number format, draft defaults, confirmation invariants. */
class ActTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID WO_ID = UUID.randomUUID();

    @Test
    void createDraft_hasDefaults() {
        var networkId = UUID.randomUUID();
        var contractorId = UUID.randomUUID();
        var storeId = UUID.randomUUID();

        Act act = Act.createDraft(UUID.randomUUID(), WO_ID, "ACT-2026-000045",
                networkId, contractorId, storeId, NOW);

        assertThat(act.number()).isEqualTo("ACT-2026-000045");
        assertThat(act.amount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(act.currency()).isEqualTo("RUB");
        assertThat(act.status()).isEqualTo(ActStatus.DRAFT);
        assertThat(act.workOrderId()).isEqualTo(WO_ID);
        assertThat(act.networkId()).isEqualTo(networkId);
        assertThat(act.contractorId()).isEqualTo(contractorId);
        assertThat(act.storeId()).isEqualTo(storeId);
        assertThat(act.confirmedAt()).isNull();
        assertThat(act.confirmedBy()).isNull();
    }

    @Test
    void createDraft_invalidNumberRejected() {
        assertThatThrownBy(() -> Act.createDraft(UUID.randomUUID(), WO_ID, "ACT-26-1",
                null, null, null, NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Act.createDraft(UUID.randomUUID(), WO_ID, "WO-2026-000045",
                null, null, null, NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Act.createDraft(UUID.randomUUID(), WO_ID, null,
                null, null, null, NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void isValidNumber_checksFormat() {
        assertThat(Act.isValidNumber("ACT-2026-000001")).isTrue();
        assertThat(Act.isValidNumber("ACT-1999-123456")).isTrue();
        assertThat(Act.isValidNumber("ACT-2026-00001")).isFalse();
        assertThat(Act.isValidNumber("ACT-2026-1234567")).isFalse();
        assertThat(Act.isValidNumber("act-2026-000001")).isFalse();
    }

    @Test
    void confirm_confirmsWithKeptAmount() {
        Act act = draft();

        act.confirm(null, UUID.randomUUID(), NOW.plusSeconds(3600));

        assertThat(act.status()).isEqualTo(ActStatus.CONFIRMED);
        assertThat(act.amount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(act.confirmedAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(act.confirmedBy()).isNotNull();
    }

    @Test
    void confirm_withAmountFinalizesTheSum() {
        Act act = draft();

        act.confirm(new BigDecimal("1500.50"), UUID.randomUUID(), NOW);

        assertThat(act.amount()).isEqualByComparingTo(new BigDecimal("1500.50"));
        assertThat(act.status()).isEqualTo(ActStatus.CONFIRMED);
    }

    @Test
    void confirm_negativeAmountRejected() {
        Act act = draft();

        assertThatThrownBy(() -> act.confirm(new BigDecimal("-1"), UUID.randomUUID(), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(act.status()).isEqualTo(ActStatus.DRAFT);
    }

    @Test
    void confirm_notDraft_conflict() {
        Act act = draft();
        act.confirm(null, UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> act.confirm(new BigDecimal("10"), UUID.randomUUID(), NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("DRAFT");
    }

    private Act draft() {
        return Act.createDraft(UUID.randomUUID(), WO_ID, "ACT-2026-000046",
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), NOW);
    }
}
