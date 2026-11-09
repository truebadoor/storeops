package ru.storeops.core.ops.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/** Инварианты агрегата Incident. */
class IncidentDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private final UUID storeId = UUID.randomUUID();
    private final UUID networkId = UUID.randomUUID();

    private Incident registered() {
        return Incident.register(UUID.randomUUID(), networkId, storeId, null, null,
                IncidentSource.MANUAL, "течь", Priority.HIGH, "описание", UUID.randomUUID(), NOW);
    }

    @Test
    void register_createsRegisteredWithEvent() {
        Incident incident = registered();

        assertThat(incident.status()).isEqualTo(IncidentStatus.REGISTERED);
        assertThat(incident.source()).isEqualTo(IncidentSource.MANUAL);
        assertThat(incident.registeredAt()).isEqualTo(NOW);
        var events = incident.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("incident.created");
        assertThat(events.getFirst().aggregateType()).isEqualTo("incident");
        assertThat(events.getFirst().payload().get("storeId")).isEqualTo(storeId.toString());
    }

    @Test
    void cancel_fromRegisteredOrInProgress() {
        Incident incident = registered();
        incident.cancel(UUID.randomUUID(), NOW);
        assertThat(incident.status()).isEqualTo(IncidentStatus.CANCELLED);

        Incident inProgress = registered();
        inProgress.cancel(UUID.randomUUID(), NOW);
        assertThat(inProgress.status()).isEqualTo(IncidentStatus.CANCELLED);
    }

    @Test
    void cancel_fromResolvedOrCancelledViolates() {
        Incident resolved = registered();
        resolved.resolve(NOW);
        assertThatThrownBy(() -> resolved.cancel(UUID.randomUUID(), NOW))
                .isInstanceOf(DomainRuleViolationException.class);

        Incident cancelled = registered();
        cancelled.cancel(UUID.randomUUID(), NOW);
        assertThatThrownBy(() -> cancelled.cancel(UUID.randomUUID(), NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void resolve_fromRegisteredSetsResolvedAt() {
        Incident incident = registered();

        incident.resolve(NOW.plus(java.time.Duration.ofHours(2)));

        assertThat(incident.status()).isEqualTo(IncidentStatus.RESOLVED);
        assertThat(incident.resolvedAt()).isEqualTo(NOW.plus(java.time.Duration.ofHours(2)));
    }

    @Test
    void resolve_fromCancelledViolates() {
        Incident incident = registered();
        incident.cancel(UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> incident.resolve(NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void resolve_idempotentViolationOnSecondCall() {
        Incident incident = registered();
        incident.resolve(NOW);

        assertThatThrownBy(() -> incident.resolve(NOW)).isInstanceOf(DomainRuleViolationException.class);
    }
}
