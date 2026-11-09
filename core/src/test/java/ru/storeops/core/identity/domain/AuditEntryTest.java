package ru.storeops.core.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainEvent;

/** Маппинг доменного события → строка аудита; актор из payload (договорённость). */
class AuditEntryTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID AGGREGATE_ID = UUID.fromString("ccccccc1-0000-0000-0000-000000000001");
    private static final UUID ACTOR_ID = UUID.fromString("ccccccc2-0000-0000-0000-000000000002");
    private static final UUID NETWORK_ID = UUID.fromString("ccccccc3-0000-0000-0000-000000000003");

    @Test
    void ofEvent_mapsActionEntityAndActorFromPayload() {
        var event = new DomainEvent(UUID.randomUUID(), NOW, "work_order", AGGREGATE_ID, "wo.assigned",
                Map.of("actorUserId", ACTOR_ID.toString(),
                        "actorUsername", "dispatcher1",
                        "networkId", NETWORK_ID.toString(),
                        "technicianId", ACTOR_ID.toString()));

        var entry = AuditEntry.ofEvent(event);

        assertThat(entry.id()).isNull();
        assertThat(entry.occurredAt()).isEqualTo(NOW);
        assertThat(entry.action()).isEqualTo("wo.assigned");
        assertThat(entry.entityType()).isEqualTo("work_order");
        assertThat(entry.entityId()).isEqualTo(AGGREGATE_ID.toString());
        assertThat(entry.actorUserId()).isEqualTo(ACTOR_ID);
        assertThat(entry.actorUsername()).isEqualTo("dispatcher1");
        assertThat(entry.networkId()).isEqualTo(NETWORK_ID);
        assertThat(entry.payload()).isEqualTo(event.payload());
    }

    @Test
    void ofEvent_withoutActor_leavesActorFieldsNull() {
        var event = new DomainEvent(UUID.randomUUID(), NOW, "user", AGGREGATE_ID, "pm.generated",
                Map.of("some", "value"));

        var entry = AuditEntry.ofEvent(event);

        assertThat(entry.actorUserId()).isNull();
        assertThat(entry.actorUsername()).isNull();
        assertThat(entry.networkId()).isNull();
        assertThat(entry.entityId()).isEqualTo(AGGREGATE_ID.toString());
    }

    @Test
    void ofEvent_withMalformedActorUuid_fallsBackToNull() {
        var event = new DomainEvent(UUID.randomUUID(), NOW, "user", AGGREGATE_ID, "user.created",
                Map.of("actorUserId", "not-a-uuid"));

        assertThat(AuditEntry.ofEvent(event).actorUserId()).isNull();
    }

    @Test
    void manualCapture_recordsLoginAction() {
        var entry = AuditEntry.manual(NOW, "login_failure", "auth", "ghost",
                null, "ghost", null, Map.of("outcome", "failure"));

        assertThat(entry.id()).isNull();
        assertThat(entry.action()).isEqualTo("login_failure");
        assertThat(entry.entityType()).isEqualTo("auth");
        assertThat(entry.entityId()).isEqualTo("ghost");
        assertThat(entry.actorUserId()).isNull();
        assertThat(entry.actorUsername()).isEqualTo("ghost");
        assertThat(entry.payload()).containsEntry("outcome", "failure");
    }
}
