package ru.storeops.core.ops.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Полная матрица переходов агрегата WorkOrder (чистый JUnit, без Spring):
 * валидные переходы, все невалидные → DomainRuleViolationException, проверки актёров,
 * история статусов, доменные события, SLA-флаги.
 */
class WorkOrderDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private final UUID networkId = UUID.randomUUID();
    private final UUID storeId = UUID.randomUUID();
    private final UUID incidentId = UUID.randomUUID();
    private final UUID contractorId = UUID.randomUUID();
    private final UUID technicianId = UUID.randomUUID();
    private final UUID dispatcherId = UUID.randomUUID();
    private final UUID otherTechnicianId = UUID.randomUUID();

    // ============================ фабрики ============================

    private WorkOrder newWorkOrder() {
        return WorkOrder.createNew(UUID.randomUUID(), "WO-2026-000001", networkId, storeId, null,
                WorkOrderOrigin.INCIDENT, incidentId, null, "Инцидент: течь", "описание",
                Priority.HIGH, UUID.randomUUID(), dispatcherId, List.of(), NOW);
    }

    private WorkOrder assigned() {
        WorkOrder wo = newWorkOrder();
        wo.assign(contractorId, technicianId, NOW.plus(java.time.Duration.ofHours(2)), NOW.plus(java.time.Duration.ofHours(4)),
                NOW.plus(java.time.Duration.ofMinutes(60)), NOW.plus(java.time.Duration.ofMinutes(120)), NOW.plus(java.time.Duration.ofMinutes(480)),
                dispatcherId, null, NOW);
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder acknowledged() {
        WorkOrder wo = assigned();
        wo.acknowledge(technicianId, NOW.plus(java.time.Duration.ofMinutes(10)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder enRoute() {
        WorkOrder wo = acknowledged();
        wo.enRoute(technicianId, NOW.plus(java.time.Duration.ofMinutes(20)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder inProgress() {
        WorkOrder wo = enRoute();
        wo.checkIn(technicianId, NOW.plus(java.time.Duration.ofMinutes(30)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder submitted() {
        WorkOrder wo = inProgress();
        wo.submit(technicianId, "готово", NOW.plus(java.time.Duration.ofHours(1)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder accepted() {
        WorkOrder wo = submitted();
        wo.accept(dispatcherId, NOW.plus(java.time.Duration.ofHours(2)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder reopened() {
        WorkOrder wo = submitted();
        wo.reject(dispatcherId, "не устранено", NOW.plus(java.time.Duration.ofMinutes(480)), NOW.plus(java.time.Duration.ofHours(2)));
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder cancelled() {
        WorkOrder wo = assigned();
        wo.cancel(dispatcherId, "дубль", NOW);
        wo.pullDomainEvents();
        return wo;
    }

    private WorkOrder closed() {
        WorkOrder wo = accepted();
        wo.close(dispatcherId, "принято", NOW.plus(java.time.Duration.ofHours(3)));
        wo.pullDomainEvents();
        return wo;
    }

    // ============================ создание ============================

    @Test
    void create_newStatusAndCreatedEventAndFirstHistoryEntry() {
        WorkOrder wo = newWorkOrder();

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.NEW);
        assertThat(wo.number()).isEqualTo("WO-2026-000001");
        assertThat(wo.createdAt()).isEqualTo(NOW);
        assertThat(wo.history()).hasSize(1);
        assertThat(wo.history().getFirst().from()).isNull();
        assertThat(wo.history().getFirst().to()).isEqualTo(WorkOrderStatus.NEW);
        var events = wo.pullDomainEvents();
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().type()).isEqualTo("wo.created");
        assertThat(events.getFirst().payload().get("incidentId")).isEqualTo(incidentId.toString());
    }

    @Test
    void create_incidentOriginWithoutIncidentViolates() {
        assertThatThrownBy(() -> WorkOrder.createNew(UUID.randomUUID(), "WO-2026-000002", networkId,
                storeId, null, WorkOrderOrigin.INCIDENT, null, null, "заголовок", null,
                Priority.MEDIUM, null, null, List.of(), NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void create_pmOriginWithoutPlanViolates() {
        assertThatThrownBy(() -> WorkOrder.createNew(UUID.randomUUID(), "WO-2026-000003", networkId,
                storeId, null, WorkOrderOrigin.PM, null, null, "заголовок", null,
                Priority.MEDIUM, null, null, List.of(), NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ assign ============================

    @Test
    void assign_fromNewToAssigned() {
        WorkOrder wo = newWorkOrder();

        wo.assign(contractorId, technicianId, null, null, NOW.plus(java.time.Duration.ofMinutes(60)), NOW.plus(java.time.Duration.ofMinutes(120)),
                NOW.plus(java.time.Duration.ofMinutes(480)), dispatcherId, "комментарий", NOW);

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.ASSIGNED);
        assertThat(wo.contractorId()).isEqualTo(contractorId);
        assertThat(wo.technicianId()).isEqualTo(technicianId);
        assertThat(wo.reactionDeadline()).isEqualTo(NOW.plus(java.time.Duration.ofMinutes(60)));
        assertThat(wo.arrivalDeadline()).isEqualTo(NOW.plus(java.time.Duration.ofMinutes(120)));
        assertThat(wo.resolutionDeadline()).isEqualTo(NOW.plus(java.time.Duration.ofMinutes(480)));
        assertThat(wo.history()).extracting(StatusChange::to)
                .containsExactly(WorkOrderStatus.NEW, WorkOrderStatus.ASSIGNED);
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString())
                .containsExactly("wo.created", "wo.assigned");
    }

    @Test
    void assign_fromReopenedToAssigned() {
        WorkOrder wo = reopened();

        wo.assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW);

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.ASSIGNED);
    }

    @Test
    void assign_duplicateAssignmentConflicts() {
        WorkOrder wo = assigned();

        assertThatThrownBy(() -> wo.assign(contractorId, technicianId, null, null, NOW, NOW, NOW,
                dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class)
                .hasMessageContaining("reassign");
        assertThat(wo.status()).isEqualTo(WorkOrderStatus.ASSIGNED);
    }

    @Test
    void assign_fromNonNewOrReopenedStatesConflicts() {
        assertThatThrownBy(() -> acknowledged().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> enRoute().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> inProgress().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().assign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ reassign ============================

    @Test
    void reassign_fromActiveStatesToAssigned() {
        for (WorkOrder wo : List.of(assigned(), acknowledged(), enRoute(), inProgress())) {
            wo.reassign(contractorId, otherTechnicianId, null, null, NOW, NOW, NOW, dispatcherId, "замена", NOW);
            assertThat(wo.status()).isEqualTo(WorkOrderStatus.ASSIGNED);
            assertThat(wo.technicianId()).isEqualTo(otherTechnicianId);
            assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString())
                    .contains("wo.reassigned");
        }
    }

    @Test
    void reassign_withWindowOverwrites_keepsWindowWhenAbsent() {
        // #81: явная пара окно → перезапись
        WorkOrder wo = assigned();
        wo.reassign(contractorId, otherTechnicianId,
                NOW.plusSeconds(3600), NOW.plusSeconds(7200), NOW, NOW, NOW, dispatcherId, "окно задано", NOW);
        assertThat(wo.plannedWindowFrom()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(wo.plannedWindowTo()).isEqualTo(NOW.plusSeconds(7200));
        // #81: окно не задано → прежнее сохраняется (никаких дефолтов «сейчас..+4ч»)
        wo.reassign(contractorId, otherTechnicianId, null, null, NOW, NOW, NOW, dispatcherId, "без окна", NOW);
        assertThat(wo.plannedWindowFrom()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(wo.plannedWindowTo()).isEqualTo(NOW.plusSeconds(7200));
    }

    @Test
    void reassign_fromInactiveStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> reopened().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().reassign(contractorId, technicianId, null, null, NOW, NOW, NOW, dispatcherId, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ acknowledge ============================

    @Test
    void acknowledge_assignedToAcknowledgedByAssignedTechnician() {
        WorkOrder wo = assigned();

        wo.acknowledge(technicianId, NOW.plus(java.time.Duration.ofMinutes(5)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.ACKNOWLEDGED);
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.acknowledged");
    }

    @Test
    void acknowledge_byOtherTechnicianDenied() {
        WorkOrder wo = assigned();

        assertThatThrownBy(() -> wo.acknowledge(otherTechnicianId, NOW))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void acknowledge_withoutTechnicianDenied() {
        WorkOrder wo = assigned();

        assertThatThrownBy(() -> wo.acknowledge(null, NOW)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void acknowledge_fromNonAssignedStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().acknowledge(technicianId, NOW)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> acknowledged().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> enRoute().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> inProgress().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().acknowledge(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ en_route ============================

    @Test
    void enRoute_acknowledgedToEnRoute() {
        WorkOrder wo = acknowledged();

        wo.enRoute(technicianId, NOW.plus(java.time.Duration.ofMinutes(15)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.EN_ROUTE);
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.en_route");
    }

    @Test
    void enRoute_byOtherTechnicianDenied() {
        assertThatThrownBy(() -> acknowledged().enRoute(otherTechnicianId, NOW))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void enRoute_fromNonAcknowledgedStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().enRoute(technicianId, NOW)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> assigned().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> enRoute().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> inProgress().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().enRoute(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ check-in ============================

    @Test
    void checkIn_enRouteToInProgress() {
        WorkOrder wo = enRoute();

        wo.checkIn(technicianId, NOW.plus(java.time.Duration.ofMinutes(40)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.IN_PROGRESS);
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.checkin");
    }

    @Test
    void checkIn_reopenedToInProgress() {
        WorkOrder wo = reopened();
        // после reject техник остаётся назначенным — чек-ин из REOPENED допустим
        wo.checkIn(technicianId, NOW.plus(java.time.Duration.ofMinutes(40)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.IN_PROGRESS);
    }

    @Test
    void checkIn_inProgressIsIdempotent() {
        WorkOrder wo = inProgress();
        int historyBefore = wo.history().size();

        wo.checkIn(technicianId, NOW.plus(java.time.Duration.ofMinutes(50)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.IN_PROGRESS);
        assertThat(wo.history()).hasSize(historyBefore);
        assertThat(wo.pullDomainEvents()).isEmpty();
    }

    @Test
    void checkIn_byOtherTechnicianDenied() {
        assertThatThrownBy(() -> enRoute().checkIn(otherTechnicianId, NOW)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void checkIn_fromTerminalStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().checkIn(technicianId, NOW)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> assigned().checkIn(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().checkIn(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().checkIn(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().checkIn(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().checkIn(technicianId, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ submit ============================

    @Test
    void submit_inProgressToSubmitted() {
        WorkOrder wo = inProgress();

        wo.submit(technicianId, "работы выполнены", NOW.plus(java.time.Duration.ofHours(1)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.SUBMITTED);
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.submitted");
    }

    @Test
    void submit_byOtherTechnicianDenied() {
        assertThatThrownBy(() -> inProgress().submit(otherTechnicianId, null, NOW))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void submit_fromNonInProgressStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().submit(technicianId, null, NOW)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> assigned().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> acknowledged().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> enRoute().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().submit(technicianId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ accept / reject ============================

    @Test
    void accept_submittedToAccepted() {
        WorkOrder wo = submitted();

        wo.accept(dispatcherId, NOW.plus(java.time.Duration.ofHours(2)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.ACCEPTED);
        assertThat(wo.acceptedAt()).isEqualTo(NOW.plus(java.time.Duration.ofHours(2)));
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.accepted");
    }

    @Test
    void accept_fromNonSubmittedStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().accept(dispatcherId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> assigned().accept(dispatcherId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().accept(dispatcherId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().accept(dispatcherId, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().accept(dispatcherId, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void reject_submittedToReopenedAndRestartsResolutionDeadline() {
        WorkOrder wo = submitted();
        Instant newResolution = NOW.plus(java.time.Duration.ofMinutes(480));

        wo.reject(dispatcherId, "дефект не устранён", newResolution, NOW.plus(java.time.Duration.ofHours(2)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.REOPENED);
        assertThat(wo.resolutionDeadline()).isEqualTo(newResolution);
        assertThat(wo.history()).extracting(StatusChange::to).contains(WorkOrderStatus.REOPENED);
        var events = wo.pullDomainEvents();
        assertThat(events).extracting(e -> e.type().toString()).contains("wo.rejected");
        assertThat(events.getLast().payload().get("reason")).isEqualTo("дефект не устранён");
    }

    @Test
    void reject_fromNonSubmittedStatesConflicts() {
        assertThatThrownBy(() -> newWorkOrder().reject(dispatcherId, "причина", NOW, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> inProgress().reject(dispatcherId, "причина", NOW, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> reopened().reject(dispatcherId, "причина", NOW, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().reject(dispatcherId, "причина", NOW, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ close ============================

    @Test
    void close_acceptedToClosed() {
        WorkOrder wo = accepted();

        wo.close(dispatcherId, "принято в эксплуатацию", NOW.plus(java.time.Duration.ofHours(3)));

        assertThat(wo.status()).isEqualTo(WorkOrderStatus.CLOSED);
        assertThat(wo.closedAt()).isEqualTo(NOW.plus(java.time.Duration.ofHours(3)));
        assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.closed");
    }

    @Test
    void close_withoutAcceptedConflicts() {
        assertThatThrownBy(() -> newWorkOrder().close(dispatcherId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> assigned().close(dispatcherId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> submitted().close(dispatcherId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().close(dispatcherId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().close(dispatcherId, null, NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ cancel ============================

    @Test
    void cancel_fromActiveStatesToCancelled() {
        for (WorkOrder wo : List.of(newWorkOrder(), assigned(), acknowledged(), enRoute(), inProgress())) {
            wo.cancel(dispatcherId, "неактуально", NOW);
            assertThat(wo.status()).isEqualTo(WorkOrderStatus.CANCELLED);
            assertThat(wo.cancelReason()).isEqualTo("неактуально");
            assertThat(wo.pullDomainEvents()).extracting(e -> e.type().toString()).contains("wo.cancelled");
        }
    }

    @Test
    void cancel_fromLateStatesConflicts() {
        assertThatThrownBy(() -> submitted().cancel(dispatcherId, "причина", NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> accepted().cancel(dispatcherId, "причина", NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> closed().cancel(dispatcherId, "причина", NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> reopened().cancel(dispatcherId, "причина", NOW)).isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> cancelled().cancel(dispatcherId, "причина", NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void cancel_withoutReasonViolates() {
        assertThatThrownBy(() -> assigned().cancel(dispatcherId, "  ", NOW)).isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ SLA-флаги ============================

    @Test
    void markSlaBreached_setsFlagAndEmitsEventOnce() {
        WorkOrder wo = assigned();

        wo.markSlaBreached("REACTION", NOW.plus(java.time.Duration.ofMinutes(61)));
        wo.markSlaBreached("REACTION", NOW.plus(java.time.Duration.ofMinutes(62))); // идемпотентно

        assertThat(wo.reactionBreached()).isTrue();
        assertThat(wo.arrivalBreached()).isFalse();
        assertThat(wo.resolutionBreached()).isFalse();
        long breachEvents = wo.pullDomainEvents().stream()
                .filter(e -> e.type().equals("wo.sla_breached")).count();
        assertThat(breachEvents).isEqualTo(1);
    }

    @Test
    void markSlaBreached_unknownKindRejected() {
        assertThatThrownBy(() -> assigned().markSlaBreached("UNKNOWN", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void markSlaEscalated_emitsEvent() {
        WorkOrder wo = assigned();

        wo.markSlaEscalated("RESOLUTION", 2, NOW);

        var events = wo.pullDomainEvents();
        assertThat(events).extracting(e -> e.type().toString()).contains("wo.sla_escalated");
        assertThat(events.getLast().payload().get("level")).isEqualTo(2);
    }

    // ============================ история ============================

    @Test
    void history_accumulatesEveryTransition() {
        WorkOrder wo = submitted();

        wo.accept(dispatcherId, NOW.plus(java.time.Duration.ofHours(2)));
        wo.close(dispatcherId, null, NOW.plus(java.time.Duration.ofHours(3)));

        assertThat(wo.history()).extracting(StatusChange::to).containsExactly(
                WorkOrderStatus.NEW, WorkOrderStatus.ASSIGNED, WorkOrderStatus.ACKNOWLEDGED,
                WorkOrderStatus.EN_ROUTE, WorkOrderStatus.IN_PROGRESS, WorkOrderStatus.SUBMITTED,
                WorkOrderStatus.ACCEPTED, WorkOrderStatus.CLOSED);
        assertThat(wo.history()).allSatisfy(change -> assertThat(change.at()).isNotNull());
    }

    // ============================ чек-лист ============================

    @Test
    void checklistTemplate_copiedOnCreation() {
        var checklist = List.<Map<String, Object>>of(Map.of("id", "1", "question", "Компрессор в норме?"));
        WorkOrder wo = WorkOrder.createNew(UUID.randomUUID(), "WO-2026-000009", networkId, storeId, null,
                WorkOrderOrigin.PM, null, UUID.randomUUID(), "ППР холодильного", null,
                Priority.MEDIUM, null, null, checklist, NOW);

        assertThat(wo.checklistTemplate()).hasSize(1);
        assertThat(wo.checklistTemplate().getFirst()).containsEntry("question", "Компрессор в норме?");
    }
}
