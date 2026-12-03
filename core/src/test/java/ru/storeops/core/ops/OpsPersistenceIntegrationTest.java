package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.flow.infrastructure.persistence.OutboxPoller;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.ops.application.IncidentService;
import ru.storeops.core.ops.application.PmPlanService;
import ru.storeops.core.ops.application.WorkOrderService;
import ru.storeops.core.ops.application.dto.AssignRequest;
import ru.storeops.core.ops.application.dto.CancelRequest;
import ru.storeops.core.ops.application.dto.CloseRequest;
import ru.storeops.core.ops.application.dto.GenerateRequest;
import ru.storeops.core.ops.application.dto.IncidentCreateRequest;
import ru.storeops.core.ops.application.dto.PmPlanUpsertRequest;
import ru.storeops.core.ops.application.dto.WorkOrderView;
import ru.storeops.core.ops.domain.IncidentFilter;
import ru.storeops.core.ops.domain.IncidentStatus;
import ru.storeops.core.ops.support.OpsFakePortsConfig;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeContractZoneLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeNetworkStoresLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeSlaPolicyLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeStoreLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.FakeUserLookup;
import ru.storeops.core.ops.support.OpsFakePortsConfig.RecordingSlaTimer;
import ru.storeops.core.ops.support.OpsTestDataSeeder;
import ru.storeops.core.ops.support.OpsTestDataSeeder.OpsTestData;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Интеграционные контракты ops: репозитории (round-trip, история, номера), события в
 * outbox после переходов (EventPublisher + OutboxRecordRepository), SLA-таймеры,
 * идемпотентность генерации ППР, валидации актёров. Текущая роль задаётся через
 * SecurityContextHolder (как её устанавливает JWT-фильтр).
 */
@Import(OpsFakePortsConfig.class)
class OpsPersistenceIntegrationTest extends AbstractIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired WorkOrderService workOrderService;
    @Autowired IncidentService incidentService;
    @Autowired PmPlanService pmPlanService;
    @Autowired OutboxRecordRepository outboxRepository;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired ClockPort clock;
    @Autowired FakeUserLookup users;
    @Autowired FakeSlaPolicyLookup policies;
    @Autowired FakeStoreLookup stores;
    @Autowired FakeContractZoneLookup contracts;
    @Autowired FakeNetworkStoresLookup networkStores;
    @Autowired RecordingSlaTimer slaTimer;

    OpsTestData d;
    UUID incidentId;

    @BeforeEach
    void setUp() {
        slaTimer.reset();
        contracts.reset();
        networkStores.reset();
        stores.reset();
        policies.clear();
        users.clear();
        outboxRepository.deleteAll();

        d = OpsTestDataSeeder.seed(jdbc, users, policies, stores, contracts, networkStores);
        runAs(dispatcher());

        var view = incidentService.create(new IncidentCreateRequest(d.store1Id(), null,
                "течь холодильника", "MEDIUM", "Течёт хладагент"));
        incidentId = view.id();
        outboxRepository.deleteAll(); // события создания не нужны следующим проверкам
        TestClockConfiguration.CLOCK.set(Instant.parse("2026-11-09T10:00:00Z"));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    // ============================ номера ============================

    @Test
    void workOrderNumbersUniqueAndFormatted() {
        var wo1 = assign();
        var view2 = incidentService.create(new IncidentCreateRequest(d.store2Id(), null,
                "поломка", "LOW", "Вторая заявка"));
        runAs(dispatcher());
        var wo2 = workOrderService.assign(
                UUID.fromString(view2.workOrderId().toString()), assignRequest());
        outboxRepository.deleteAll();

        assertThat(wo1.number()).matches("WO-2026-\\d{6}");
        assertThat(wo2.number()).matches("WO-2026-\\d{6}");
        assertThat(wo1.number()).isNotEqualTo(wo2.number());

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE number IN (?, ?)", Integer.class,
                wo1.number(), wo2.number());
        assertThat(count).isEqualTo(2);
    }

    // ============================ события в outbox ============================

    @Test
    void assignPublishesWoAssignedEventToOutbox() {
        WorkOrderView wo = assign();

        var outboxRows = outboxRepository.findAll().stream()
                .filter(r -> r.aggregateId().equals(wo.id().toString()))
                .toList();
        assertThat(outboxRows).hasSize(1);
        assertThat(outboxRows.getFirst().eventType()).isEqualTo("wo.assigned");
        assertThat(outboxRows.getFirst().status()).isEqualTo("NEW");
        // payload() возвращает конверт outbox; полезная нагрузка — вложенный "payload"
        @SuppressWarnings("unchecked")
        var eventPayload = (Map<String, Object>) outboxRows.getFirst().payload().get("payload");
        assertThat(eventPayload.get("actorUserId")).isEqualTo(d.dispatcherId().toString());
        assertThat(eventPayload.get("contractorId")).isEqualTo(d.contractorXId().toString());

        // dispatch через poller до обработчиков (изолированная точка EVENTS_MODE);
        // tick() в проде вызывается в транзакции (@Transactional) — повторяем через TransactionTemplate
        new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .executeWithoutResult(s -> new OutboxPoller(outboxRepository, List.of(), clock).tick());
        assertThat(outboxRepository.findAll().getFirst().status()).isEqualTo("PROCESSED");
    }

    @Test
    void incidentCreationWritesIncidentCreatedAndWoCreated() {
        var view = incidentService.create(new IncidentCreateRequest(d.store2Id(), null,
                "поломка", "MEDIUM", "Не работает касса"));

        var types = outboxRepository.findAll().stream().map(r -> r.eventType()).toList();
        assertThat(types).contains("incident.created", "wo.created");
        UUID woId = UUID.fromString(view.workOrderId().toString());
        var wo = jdbc.queryForMap("SELECT origin, incident_id, status, sla_policy_id FROM work_order WHERE id = ?", woId);
        assertThat(wo.get("origin")).isEqualTo("INCIDENT");
        assertThat(String.valueOf(wo.get("incident_id"))).isEqualTo(view.id().toString());
        assertThat(wo.get("status")).isEqualTo("NEW");
        assertThat(String.valueOf(wo.get("sla_policy_id"))).isEqualTo(d.slaPolicyId().toString());
    }

    // ============================ SLA-дедлайны и таймеры ============================

    @Test
    void assignComputesDeadlinesFromPolicyAndSchedulesTimers() {
        WorkOrderView wo = assign();

        Instant now = clock.now();
        assertThat(wo.reactionDeadline()).isEqualTo(now.plusSeconds(60 * 60));
        assertThat(wo.arrivalDeadline()).isEqualTo(now.plusSeconds(120 * 60));
        assertThat(wo.resolutionDeadline()).isEqualTo(now.plusSeconds(480 * 60));

        var specs = slaTimer.scheduled.get(wo.id());
        assertThat(specs).extracting(SlaTimerPort.SlaTimerSpec::kind)
                .containsExactlyInAnyOrder("REACTION", "ARRIVAL", "RESOLUTION");
    }

    @Test
    void fullHappyPathMarksTimersMetAndResolvesIncident() {
        WorkOrderView wo = assign();
        UUID woId = wo.id();

        runAs(tech1());
        workOrderService.acknowledge(woId);
        workOrderService.enRoute(woId);
        workOrderService.checkIn(woId, d.tech1Id());
        workOrderService.submit(woId, d.tech1Id(), null);

        runAs(dispatcher());
        workOrderService.accept(woId, d.director1Id());
        workOrderService.close(woId, new CloseRequest("принято"));

        assertThat(slaTimer.markedMet(woId, "REACTION")).isTrue();
        assertThat(slaTimer.markedMet(woId, "ARRIVAL")).isTrue();
        assertThat(slaTimer.markedMet(woId, "RESOLUTION")).isTrue();

        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, woId))
                .isEqualTo("CLOSED");

        var incident = jdbc.queryForMap("SELECT status, resolved_at FROM incident WHERE id = ?", incidentId);
        assertThat(incident.get("status")).isEqualTo(IncidentStatus.RESOLVED.name());
        assertThat(incident.get("resolved_at")).isNotNull();

        var events = outboxRepository.findAll().stream().map(r -> r.eventType()).toList();
        assertThat(events).contains("wo.assigned", "wo.acknowledged", "wo.en_route", "wo.checkin",
                "wo.submitted", "wo.accepted", "wo.closed");
    }

    @Test
    void rejectRestartsResolutionDeadlineAndTimer() {
        WorkOrderView wo = assign();
        UUID woId = wo.id();
        runAs(tech1());
        workOrderService.acknowledge(woId);
        workOrderService.enRoute(woId);
        workOrderService.checkIn(woId, d.tech1Id());
        workOrderService.submit(woId, d.tech1Id(), null);

        runAs(dispatcher());
        TestClockConfiguration.CLOCK.advance(Duration.ofHours(1));
        workOrderService.reject(woId, d.director1Id(), "дефект остался");

        Instant now = clock.now();
        var row = jdbc.queryForMap("SELECT status, resolution_deadline FROM work_order WHERE id = ?", woId);
        assertThat(row.get("status")).isEqualTo("REOPENED");
        assertThat(((java.sql.Timestamp) row.get("resolution_deadline")).toInstant())
                .isEqualTo(now.plusSeconds(480 * 60));
        var specs = slaTimer.scheduled.get(woId);
        assertThat(specs).hasSize(1);
        assertThat(specs.getFirst().kind()).isEqualTo("RESOLUTION");
    }

    // ============================ cancel ============================

    @Test
    void cancelWorkOrderPublishesEventAndCancelsTimers() {
        WorkOrderView wo = assign();

        var cancelled = workOrderService.cancel(wo.id(), "неактуально");

        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(slaTimer.calls.stream().anyMatch(c -> c.workOrderId().equals(wo.id())
                && "cancelAll".equals(c.action()))).isTrue();
        assertThat(outboxRepository.findAll().stream().map(r -> r.eventType()))
                .contains("wo.cancelled");
    }

    @Test
    void cancelIncidentCancelsLinkedNewWorkOrder() {
        UUID woId = jdbc.queryForObject(
                "SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);

        var view = incidentService.cancel(incidentId, new CancelRequest("дубль"));

        assertThat(view.status()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, woId))
                .isEqualTo("CANCELLED");
    }

    @Test
    void cancelIncidentWithWorkOrderInProgressConflicts() {
        UUID woId = jdbc.queryForObject(
                "SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);
        workOrderService.assign(woId, assignRequest());
        runAs(tech1());
        workOrderService.acknowledge(woId);
        workOrderService.enRoute(woId);
        workOrderService.checkIn(woId, d.tech1Id());

        runAs(dispatcher());
        assertThatThrownBy(() -> incidentService.cancel(incidentId, new CancelRequest("поздно")))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ валидации актёров ============================

    @Test
    void acknowledgeByOtherTechnicianDenied() {
        WorkOrderView wo = assign();

        runAs(techOther());
        assertThatThrownBy(() -> workOrderService.acknowledge(wo.id()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void acknowledgeWithoutTechnicianRoleDenied() {
        WorkOrderView wo = assign();

        runAs(dispatcher()); // роль не TECHNICIAN
        assertThatThrownBy(() -> workOrderService.acknowledge(wo.id()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void acceptByNonStoreDirectorDenied() {
        WorkOrderView wo = assign();
        UUID woId = wo.id();
        runAs(tech1());
        workOrderService.acknowledge(woId);
        workOrderService.enRoute(woId);
        workOrderService.checkIn(woId, d.tech1Id());
        workOrderService.submit(woId, d.tech1Id(), null);

        // директор другого магазина того же объекта наряда — не тот storeId
        assertThatThrownBy(() -> workOrderService.accept(woId, d.director2Id()))
                .isInstanceOf(AccessDeniedException.class);
        // вовсе не директор
        assertThatThrownBy(() -> workOrderService.accept(woId, d.dispatcherId()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void assignWithoutContractCoverageDenied() {
        runAs(dispatcher());
        UUID woId = jdbc.queryForObject(
                "SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);

        // подрядчик Y не покрыт зоной (фейк порта договоров)
        assertThatThrownBy(() -> workOrderService.assign(woId,
                new AssignRequest(d.contractorYId(), d.techYId(), null, null, null)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("договор");
    }

    @Test
    void assignTechnicianOfAnotherContractorViolates() {
        runAs(dispatcher());
        UUID woId = jdbc.queryForObject(
                "SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);

        // техник Y не принадлежит подрядчику X
        assertThatThrownBy(() -> workOrderService.assign(woId,
                new AssignRequest(d.contractorXId(), d.techYId(), null, null, null)))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void doubleAssignConflicts() {
        WorkOrderView wo = assign();

        assertThatThrownBy(() -> workOrderService.assign(wo.id(), assignRequest()))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    // ============================ история статусов ============================

    @Test
    void historyPersistedForEveryTransition() {
        WorkOrderView wo = assign();
        UUID woId = wo.id();
        runAs(tech1());
        workOrderService.acknowledge(woId);

        var rows = jdbc.queryForList(
                "SELECT from_status, to_status, actor_user_id FROM wo_status_history WHERE work_order_id = ? ORDER BY id",
                woId);
        assertThat(rows).extracting(r -> r.get("to_status"))
                .containsExactly("NEW", "ASSIGNED", "ACKNOWLEDGED");
        assertThat(String.valueOf(rows.get(0).get("actor_user_id"))).isEqualTo(d.dispatcherId().toString());
    }

    @Test
    void snapshotReturnsPublishedLanguageView() {
        WorkOrderView wo = assign();

        var snap = workOrderService.snapshot(wo.id());
        assertThat(snap.id()).isEqualTo(wo.id());
        assertThat(snap.status()).isEqualTo("ASSIGNED");
        assertThat(snap.contractorId()).isEqualTo(d.contractorXId());
        assertThat(snap.reactionDeadline()).isEqualTo(wo.reactionDeadline());
    }

    @Test
    void unknownWorkOrderNotFound() {
        assertThatThrownBy(() -> workOrderService.snapshot(UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    // ============================ ППР: идемпотентность ============================

    @Test
    void pmGenerationIsIdempotentAndCopiesChecklist() {
        UUID planId = createPlan();
        runAs(dispatcher());

        var first = pmPlanService.generate(planId, new GenerateRequest(List.of(d.store1Id(), d.store2Id()), null, null));
        assertThat(first).hasSize(2);
        assertThat(first).allMatch(wo -> "PM".equals(wo.origin()));
        assertThat(first.get(0).checklistTemplate()).isNotEmpty();

        var second = pmPlanService.generate(planId, new GenerateRequest(List.of(d.store1Id(), d.store2Id()), null, null));
        assertThat(second).extracting(WorkOrderView::id)
                .containsExactlyInAnyOrderElementsOf(first.stream().map(WorkOrderView::id).toList());

        Integer woCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM work_order WHERE pm_plan_id = ?", Integer.class, planId);
        assertThat(woCount).isEqualTo(2);

        var events = outboxRepository.findAll().stream().map(r -> r.eventType()).toList();
        assertThat(events).containsOnlyOnce("pm.generated");

        var checklist = jdbc.queryForMap(
                "SELECT checklist_template FROM work_order WHERE id = ?", first.getFirst().id());
        assertThat((Object) checklist.get("checklist_template")).isNotNull();
    }

    @Test
    void generateDueCreatesOrdersForDuePlansAndAdvancesWindow() {
        UUID planId = createPlan();
        TestClockConfiguration.CLOCK.advance(Duration.ofDays(31)); // next_due_at стал прошедшим

        int created = pmPlanService.generateDue();
        assertThat(created).isEqualTo(2);

        Instant nextDue = jdbc.queryForObject("SELECT next_due_at FROM pm_plan WHERE id = ?",
                Instant.class, planId);
        assertThat(nextDue).isAfter(clock.now().minusSeconds(1));

        int secondRunCreated = pmPlanService.generateDue(); // идемпотентно, окно сдвинуто
        assertThat(secondRunCreated).isZero();
    }

    // ============================ helpers ============================

    private WorkOrderView assign() {
        runAs(dispatcher());
        UUID woId = jdbc.queryForObject(
                "SELECT id FROM work_order WHERE incident_id = ?", UUID.class, incidentId);
        return workOrderService.assign(woId, assignRequest());
    }

    private AssignRequest assignRequest() {
        return new AssignRequest(d.contractorXId(), d.tech1Id(),
                clock.now().plus(java.time.Duration.ofHours(2)), clock.now().plus(java.time.Duration.ofHours(4)), null);
    }

    private UUID createPlan() {
        runAs(dispatcher());
        var plan = pmPlanService.create(new PmPlanUpsertRequest(d.networkId(), "ППР холодильники",
                "MONTHLY", "REFRIGERATION", "плановое обслуживание", 2, d.slaPolicyId(),
                List.of(Map.of("id", "1", "question", "Температура в норме?")),
                clock.now().plus(Duration.ofDays(30))));
        return plan.id();
    }

    private CurrentUser dispatcher() {
        return new CurrentUser(d.dispatcherId(), "disp", "Диспетчер", Set.of(Role.DISPATCHER), null, null, null);
    }

    private CurrentUser tech1() {
        return new CurrentUser(d.tech1Id(), "tech1", "Техник Один", Set.of(Role.TECHNICIAN), null, null, d.contractorXId());
    }

    private CurrentUser techOther() {
        return new CurrentUser(d.techOtherId(), "tech2", "Техник Другой", Set.of(Role.TECHNICIAN), null, null, d.contractorXId());
    }

    // ============================ имена регистраторов (#205) ============================

    @Test
    void incidentViewsEnrichRegisteredByName() {
        // list: батч-обогащение (регистратор — dispatcher из сида).
        // Фильтр по сети сида: общая тест-БД накапливает инциденты (52 из V200__demo_seed
        // + свои от каждого теста), а без сортировки состав страницы 0 нестабилен (#321) —
        // точечный фильтр делает проверку детерминированной (как в тесте ниже).
        var list = incidentService.list(
                new IncidentFilter(d.networkId(), null, null, null, null),
                new PageRequest(0, 20, List.of()));
        var view = list.content().stream().filter(i -> i.id().equals(incidentId)).findFirst().orElseThrow();
        assertThat(view.registeredBy()).isEqualTo(d.dispatcherId());
        assertThat(view.registeredByName()).isEqualTo("Диспетчер");

        // get-by-id: имя обогащается так же
        var got = incidentService.get(incidentId);
        assertThat(got.registeredByName()).isEqualTo("Диспетчер");
    }

    @Test
    void telemetryIncidentWithoutRegisteredBy_nameIsNull() {
        // авто-инцидент сенсора (registered_by NULL) — read-модель имя не изобретает
        UUID autoId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO incident (id, network_id, store_id, source, category, priority,
                                      description, status, registered_by, registered_at)
                VALUES (?, ?, ?, 'TELEMETRY', 'температура вне диапазона', 'HIGH',
                        'Авто-инцидент сенсора', 'REGISTERED', NULL, ?)
                """, autoId, d.networkId(), d.store1Id(),
                java.sql.Timestamp.from(Instant.parse("2026-11-09T10:00:00Z")));

        var got = incidentService.get(autoId);
        assertThat(got.source()).isEqualTo("TELEMETRY");
        assertThat(got.registeredBy()).isNull();
        assertThat(got.registeredByName()).isNull();

        var list = incidentService.list(
                new IncidentFilter(d.networkId(), d.store1Id(), null, null, null),
                new PageRequest(0, 20, List.of()));
        assertThat(list.content().stream().filter(i -> i.id().equals(autoId)).findFirst().orElseThrow()
                .registeredByName()).isNull();
    }

    private void runAs(CurrentUser user) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }
}
