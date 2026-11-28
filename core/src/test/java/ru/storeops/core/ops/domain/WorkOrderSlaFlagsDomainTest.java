package ru.storeops.core.ops.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Сброс флагов SLA-нарушений при перезапуске таймеров (#287, чистый JUnit без Spring):
 * где перезапускаются таймеры — там сбрасываются флаги. assign и reassign сбрасывают
 * все три флага (новая попытка SLA), reject — только resolutionBreached (перезапуск
 * RESOLUTION-дедлайна); после сброса первое нарушение новой попытки снова публикует
 * wo.sla_breached.
 */
class WorkOrderSlaFlagsDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private final UUID networkId = UUID.randomUUID();
    private final UUID storeId = UUID.randomUUID();
    private final UUID incidentId = UUID.randomUUID();
    private final UUID contractorId = UUID.randomUUID();
    private final UUID technicianId = UUID.randomUUID();
    private final UUID otherTechnicianId = UUID.randomUUID();
    private final UUID dispatcherId = UUID.randomUUID();

    // ============================ фабрики ============================

    private WorkOrder newWorkOrder() {
        return WorkOrder.createNew(UUID.randomUUID(), "WO-2026-000001", networkId, storeId, null,
                WorkOrderOrigin.INCIDENT, incidentId, null, "Инцидент: течь", "описание",
                Priority.HIGH, UUID.randomUUID(), dispatcherId, List.of(), NOW);
    }

    private WorkOrder assigned() {
        WorkOrder wo = newWorkOrder();
        wo.assign(contractorId, technicianId, null, null,
                NOW.plus(Duration.ofMinutes(60)), NOW.plus(Duration.ofMinutes(240)), NOW.plus(Duration.ofMinutes(1440)),
                dispatcherId, null, NOW);
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder submitted() {
        WorkOrder wo = assigned();
        wo.acknowledge(technicianId, NOW.plus(Duration.ofMinutes(10)));
        wo.enRoute(technicianId, NOW.plus(Duration.ofMinutes(20)));
        wo.checkIn(technicianId, NOW.plus(Duration.ofMinutes(30)));
        wo.submit(technicianId, "готово", NOW.plus(Duration.ofHours(1)));
        wo.pullDomainEvents();
        return wo;
    }

    /** Нарушение всех трёх таймеров текущей попытки SLA; события нарушения сброшены. */
    private void breachAll(WorkOrder wo) {
        wo.markSlaBreached("REACTION", NOW.plus(Duration.ofMinutes(61)));
        wo.markSlaBreached("ARRIVAL", NOW.plus(Duration.ofMinutes(241)));
        wo.markSlaBreached("RESOLUTION", NOW.plus(Duration.ofMinutes(1441)));
        wo.pullDomainEvents();
    }

    private long breachEvents(WorkOrder wo) {
        return wo.pullDomainEvents().stream()
                .filter(e -> e.type().equals("wo.sla_breached")).count();
    }

    // ============================ reassign ============================

    @Test
    void reassign_resetsAllSlaFlags() {
        WorkOrder wo = assigned();
        breachAll(wo);
        assertThat(wo.reactionBreached()).isTrue();
        assertThat(wo.arrivalBreached()).isTrue();
        assertThat(wo.resolutionBreached()).isTrue();

        wo.reassign(contractorId, otherTechnicianId, null, null,
                NOW.plus(Duration.ofMinutes(60)), NOW.plus(Duration.ofMinutes(240)), NOW.plus(Duration.ofMinutes(1440)),
                dispatcherId, "замена", NOW.plus(Duration.ofMinutes(65)));

        assertThat(wo.reactionBreached()).isFalse();
        assertThat(wo.arrivalBreached()).isFalse();
        assertThat(wo.resolutionBreached()).isFalse();
    }

    @Test
    void reassign_afterResetSecondBreachEmitsEventAgain() {
        WorkOrder wo = assigned();
        wo.markSlaBreached("REACTION", NOW.plus(Duration.ofMinutes(61)));
        assertThat(breachEvents(wo)).isEqualTo(1); // первая попытка: событие выходит

        wo.reassign(contractorId, otherTechnicianId, null, null,
                NOW.plus(Duration.ofMinutes(60)), NOW.plus(Duration.ofMinutes(240)), NOW.plus(Duration.ofMinutes(1440)),
                dispatcherId, "замена", NOW.plus(Duration.ofMinutes(65)));
        wo.markSlaBreached("REACTION", NOW.plus(Duration.ofMinutes(126)));

        // вторая попытка: событие выходит снова (без сброса флага было бы 0)
        assertThat(breachEvents(wo)).isEqualTo(1);
    }

    // ============================ assign из REOPENED ============================

    @Test
    void assign_fromReopenedResetsAllSlaFlags() {
        WorkOrder wo = submitted();
        wo.reject(dispatcherId, "не устранено",
                NOW.plus(Duration.ofMinutes(1440)), NOW.plus(Duration.ofHours(2)));
        wo.pullDomainEvents();
        breachAll(wo);

        wo.assign(contractorId, technicianId, null, null,
                NOW.plus(Duration.ofMinutes(60)), NOW.plus(Duration.ofMinutes(240)), NOW.plus(Duration.ofMinutes(1440)),
                dispatcherId, null, NOW.plus(Duration.ofHours(3)));

        assertThat(wo.reactionBreached()).isFalse();
        assertThat(wo.arrivalBreached()).isFalse();
        assertThat(wo.resolutionBreached()).isFalse();
    }

    // ============================ reject ============================

    @Test
    void reject_resetsOnlyResolutionFlag() {
        WorkOrder wo = submitted();
        breachAll(wo);

        wo.reject(dispatcherId, "не устранено",
                NOW.plus(Duration.ofMinutes(1440)), NOW.plus(Duration.ofHours(2)));

        assertThat(wo.resolutionBreached()).isFalse();
        // reaction/arrival не перезапускаются — их флаги остаются
        assertThat(wo.reactionBreached()).isTrue();
        assertThat(wo.arrivalBreached()).isTrue();
    }

    @Test
    void reject_afterResetSecondResolutionBreachEmitsEventAgain() {
        WorkOrder wo = submitted();
        wo.markSlaBreached("RESOLUTION", NOW.plus(Duration.ofMinutes(1441)));
        assertThat(breachEvents(wo)).isEqualTo(1); // первая попытка: событие выходит

        wo.reject(dispatcherId, "не устранено",
                NOW.plus(Duration.ofMinutes(1440)), NOW.plus(Duration.ofHours(2)));
        wo.markSlaBreached("RESOLUTION", NOW.plus(Duration.ofHours(5)));

        // вторая попытка: событие выходит снова (без сброса флага было бы 0)
        assertThat(breachEvents(wo)).isEqualTo(1);
    }
}
