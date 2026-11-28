package ru.storeops.core.fulfillment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Visit domain (#285): interruption on work order reassign/cancel before submit. */
class VisitInterruptTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID WO_ID = UUID.randomUUID();
    private static final UUID TECH_ID = UUID.randomUUID();
    private static final double STORE_LAT = 55.751000;
    private static final double STORE_LON = 37.618000;

    @Test
    void interrupt_fromInProgress_setsInterruptedStatusAndCheckoutTime() {
        Visit visit = newVisit();
        Instant interruptedAt = NOW.plusSeconds(1800);

        visit.interrupt(interruptedAt);

        assertThat(visit.status()).isEqualTo(VisitStatus.INTERRUPTED);
        assertThat(visit.checkoutAt()).isEqualTo(interruptedAt);
    }

    @Test
    void interrupt_alreadyCompleted_conflict() {
        Visit visit = newVisit();
        visit.complete(NOW.plusSeconds(7200));

        assertThatThrownBy(() -> visit.interrupt(NOW.plusSeconds(9000)))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("Визит уже завершён");
        assertThat(visit.status()).isEqualTo(VisitStatus.COMPLETED);
    }

    private Visit newVisit() {
        return Visit.checkIn(UUID.randomUUID(), WO_ID, TECH_ID, null,
                ru.storeops.core.fulfillment.domain.CoordinateSource.GPS,
                STORE_LAT, STORE_LON, new Visit.GeoPoint(STORE_LAT, STORE_LON), 300, NOW);
    }
}
