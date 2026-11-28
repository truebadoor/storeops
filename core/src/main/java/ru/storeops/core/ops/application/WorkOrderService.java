package ru.storeops.core.ops.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.ContractorLookupPort;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.identity.application.dto.UserSnapshot;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.ops.application.dto.ActSnapshot;
import ru.storeops.core.ops.application.dto.AcceptanceSnapshot;
import ru.storeops.core.ops.application.dto.AssignRequest;
import ru.storeops.core.ops.application.dto.AttachmentSnapshot;
import ru.storeops.core.ops.application.dto.CloseRequest;
import ru.storeops.core.ops.application.dto.PartConsumptionSnapshot;
import ru.storeops.core.ops.application.dto.ReassignRequest;
import ru.storeops.core.ops.application.dto.SlaTimerSnapshot;
import ru.storeops.core.ops.application.dto.VisitSnapshot;
import ru.storeops.core.ops.application.dto.WorkOrderCreateRequest;
import ru.storeops.core.ops.application.dto.WorkOrderView;
import ru.storeops.core.ops.application.port.ActLookupPort;
import ru.storeops.core.ops.application.port.ContractZoneLookupPort;
import ru.storeops.core.ops.application.port.SlaTimerLookupPort;
import ru.storeops.core.ops.application.port.VisitInterruptionPort;
import ru.storeops.core.ops.application.port.WorkOrderAggregateLookupPort;
import ru.storeops.core.ops.application.port.WorkOrderNumberPort;
import ru.storeops.core.ops.domain.Incident;
import ru.storeops.core.ops.domain.IncidentRepository;
import ru.storeops.core.ops.domain.PmPlan;
import ru.storeops.core.ops.domain.PmPlanRepository;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.ops.domain.StatusHistoryEntry;
import ru.storeops.core.ops.domain.WorkOrder;
import ru.storeops.core.ops.domain.WorkOrderFilter;
import ru.storeops.core.ops.domain.WorkOrderOrigin;
import ru.storeops.core.ops.domain.WorkOrderRepository;
import ru.storeops.core.ops.domain.WorkOrderStatus;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases нарядов: жизненный цикл (assign → … → close), RBAC, SLA-дедлайны,
 * таймеры (SlaTimerPort), события в outbox. Также реализует
 * {@link ru.storeops.core.ops.application.port.WorkOrderPort} для fulfillment/flow.
 */
@Service
public class WorkOrderService implements ru.storeops.core.ops.application.port.WorkOrderPort {

    private static final List<Role> OPS_MANAGEMENT_ROLES =
            List.of(Role.DISPATCHER, Role.ADMIN, Role.OPERATIONS_HEAD);

    private final WorkOrderRepository workOrderRepository;
    private final IncidentRepository incidentRepository;
    private final PmPlanRepository pmPlanRepository;
    private final WorkOrderNumberPort numberPort;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher eventPublisher;
    private final SlaPolicyLookupPort slaPolicyLookupPort;
    private final UserLookupPort userLookupPort;
    private final SlaTimerPort slaTimerPort;
    private final ContractZoneLookupPort contractZoneLookupPort;
    private final StoreLookupPort storeLookupPort;
    // акт и агрегаты — владелец fulfillment/flow; в ops-тестовых контекстах без них бин нет
    private final org.springframework.beans.factory.ObjectProvider<ActLookupPort> actLookupPort;
    private final org.springframework.beans.factory.ObjectProvider<SlaTimerLookupPort> slaTimerLookupPort;
    private final org.springframework.beans.factory.ObjectProvider<WorkOrderAggregateLookupPort> aggregateLookupPort;
    private final org.springframework.beans.factory.ObjectProvider<ContractorLookupPort> contractorLookupPort;
    private final org.springframework.beans.factory.ObjectProvider<VisitInterruptionPort> visitInterruptionPort;

    public WorkOrderService(WorkOrderRepository workOrderRepository,
                            IncidentRepository incidentRepository,
                            PmPlanRepository pmPlanRepository,
                            WorkOrderNumberPort numberPort,
                            CurrentUserPort currentUserPort,
                            ClockPort clock,
                            EventPublisher eventPublisher,
                            SlaPolicyLookupPort slaPolicyLookupPort,
                            UserLookupPort userLookupPort,
                            SlaTimerPort slaTimerPort,
                            ContractZoneLookupPort contractZoneLookupPort,
                            StoreLookupPort storeLookupPort,
                            org.springframework.beans.factory.ObjectProvider<ActLookupPort> actLookupPort,
                            org.springframework.beans.factory.ObjectProvider<SlaTimerLookupPort> slaTimerLookupPort,
                            org.springframework.beans.factory.ObjectProvider<WorkOrderAggregateLookupPort> aggregateLookupPort,
                            org.springframework.beans.factory.ObjectProvider<ContractorLookupPort> contractorLookupPort,
                            org.springframework.beans.factory.ObjectProvider<VisitInterruptionPort> visitInterruptionPort) {
        this.workOrderRepository = workOrderRepository;
        this.incidentRepository = incidentRepository;
        this.pmPlanRepository = pmPlanRepository;
        this.numberPort = numberPort;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
        this.slaPolicyLookupPort = slaPolicyLookupPort;
        this.userLookupPort = userLookupPort;
        this.slaTimerPort = slaTimerPort;
        this.contractZoneLookupPort = contractZoneLookupPort;
        this.storeLookupPort = storeLookupPort;
        this.actLookupPort = actLookupPort;
        this.slaTimerLookupPort = slaTimerLookupPort;
        this.aggregateLookupPort = aggregateLookupPort;
        this.contractorLookupPort = contractorLookupPort;
        this.visitInterruptionPort = visitInterruptionPort;
    }

    // ============================ команды ============================

    /** Ручное создание наряда. origin=INCIDENT требует инцидент, origin=PM — план (см. OpenAPI). */
    @Transactional
    public WorkOrderView create(WorkOrderCreateRequest request) {
        CurrentUser user = currentUserPort.requireRole(OPS_MANAGEMENT_ROLES.toArray(Role[]::new));
        Instant now = clock.now();
        WorkOrderOrigin origin = EnumParser.parse(WorkOrderOrigin.class, request.origin(), "origin");
        Priority priority = EnumParser.parse(Priority.class, request.priority(), "priority");

        UUID networkId;
        UUID slaPolicyId = request.slaPolicyId();
        if (origin == WorkOrderOrigin.INCIDENT) {
            if (request.incidentId() == null) {
                throw new DomainRuleViolationException("Для origin=INCIDENT требуется incidentId");
            }
            Incident incident = incidentRepository.findById(request.incidentId())
                    .orElseThrow(() -> NotFoundException.of("Инцидент", request.incidentId()));
            networkId = incident.networkId();
            if (workOrderRepository.findByIncidentId(incident.id()).isPresent()) {
                throw new DomainRuleViolationException("У инцидента уже есть наряд");
            }
            if (request.storeId() != null && !request.storeId().equals(incident.storeId())) {
                throw new DomainRuleViolationException("Магазин наряда не совпадает с магазином инцидента");
            }
            if (slaPolicyId == null) {
                slaPolicyId = resolvePolicyIdByPriority(incident.priority());
            }
            WorkOrder wo = WorkOrder.createNew(UUID.randomUUID(), numberPort.next(), networkId,
                    incident.storeId(), request.equipmentId() != null ? request.equipmentId() : incident.equipmentId(),
                    origin, incident.id(), null, request.title(), request.description(), priority,
                    slaPolicyId, user.userId(), List.of(), now);
            requireWorkOrderScope(user, wo);
            workOrderRepository.save(wo);
            publishEvents(wo);
            return toView(wo, null);
        }

        // origin == PM
        if (request.pmPlanId() == null) {
            throw new DomainRuleViolationException("Для origin=PM требуется pmPlanId");
        }
        PmPlan plan = pmPlanRepository.findById(request.pmPlanId())
                .orElseThrow(() -> NotFoundException.of("План ППР", request.pmPlanId()));
        networkId = plan.networkId();
        if (slaPolicyId == null) {
            slaPolicyId = plan.slaPolicyId();
        }
        if (slaPolicyId == null) {
            slaPolicyId = resolvePolicyIdByPriority(priority);
        }
        requireStoreInNetwork(request.storeId(), networkId);
        // то же правило «один активный наряд на пару», что и в генерации ППР (#294)
        if (!workOrderRepository.findActiveByPlanAndStore(plan.id(), request.storeId()).isEmpty()) {
            throw new DomainRuleViolationException("У плана ППР уже есть активный наряд на этот магазин");
        }
        WorkOrder wo = WorkOrder.createNew(UUID.randomUUID(), numberPort.next(), networkId,
                request.storeId(), request.equipmentId(), origin, null, plan.id(),
                request.title(), request.description(), priority, slaPolicyId,
                user.userId(), plan.checklistTemplate(), now);
        requireWorkOrderScope(user, wo);
        workOrderRepository.save(wo);
        publishEvents(wo);
        return toView(wo, null);
    }

    /** NEW|REOPENED → ASSIGNED; валидация договора/зоны и техника; дедлайны SLA от now; таймеры.
     *  Решение владельца 2026-11-21 (W6): CONTRACTOR_MANAGER назначает только своего техника
     *  (contractorId форсится своим; чужой в теле — 403; наряды не своего подрядчика — 404). */
    @Transactional
    public WorkOrderView assign(UUID workOrderId, AssignRequest request) {
        CurrentUser assigner = currentUserPort.require();
        if (!assigner.hasRole(Role.CONTRACTOR_MANAGER)) {
            currentUserPort.requireRole(OPS_MANAGEMENT_ROLES.toArray(Role[]::new));
        }
        WorkOrder wo = load(workOrderId);
        requireContractorAssignScope(assigner, request.contractorId(), wo);
        requireWorkOrderScope(assigner, wo);
        validateContractCoverage(request.contractorId(), wo.storeId());
        validateTechnician(request.technicianId(), request.contractorId());
        Instant now = clock.now();
        Deadlines deadlines = computeDeadlines(wo.slaPolicyId(), now);
        wo.assign(request.contractorId(), request.technicianId(),
                request.plannedWindowFrom(), request.plannedWindowTo(),
                deadlines.reaction(), deadlines.arrival(), deadlines.resolution(),
                currentUserPort.require().userId(), request.comment(), now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        scheduleTimers(workOrderId, deadlines);
        return toView(wo, null);
    }

    /** ASSIGNED..IN_PROGRESS → ASSIGNED (новый исполнитель); дедлайны SLA перезапускаются от now.
     *  CONTRACTOR_MANAGER — как assign: только свой подрядчик (см. решение владельца 2026-11-21). */
    @Transactional
    public WorkOrderView reassign(UUID workOrderId, ReassignRequest request) {
        CurrentUser assigner = currentUserPort.require();
        if (!assigner.hasRole(Role.CONTRACTOR_MANAGER)) {
            currentUserPort.requireRole(OPS_MANAGEMENT_ROLES.toArray(Role[]::new));
        }
        WorkOrder wo = load(workOrderId);
        requireContractorAssignScope(assigner, request.contractorId(), wo);
        requireWorkOrderScope(assigner, wo);
        validateContractCoverage(request.contractorId(), wo.storeId());
        validateTechnician(request.technicianId(), request.contractorId());
        Instant now = clock.now();
        Deadlines deadlines = computeDeadlines(wo.slaPolicyId(), now);
        wo.reassign(request.contractorId(), request.technicianId(),
                request.plannedWindowFrom(), request.plannedWindowTo(),
                deadlines.reaction(), deadlines.arrival(), deadlines.resolution(),
                currentUserPort.require().userId(), request.comment(), now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        // активный визит прежнего техника прерывается (#285); порт fulfillment опционален в ops-контекстах
        visitInterruptionPort.ifAvailable(port -> port.interruptActiveVisits(workOrderId));
        scheduleTimers(workOrderId, deadlines);
        return toView(wo, null);
    }

    /** → CANCELLED с причиной; SLA-таймеры отменяются. */
    @Transactional
    public WorkOrderView cancel(UUID workOrderId, String reason) {
        CurrentUser user = currentUserPort.requireRole(OPS_MANAGEMENT_ROLES.toArray(Role[]::new));
        WorkOrder wo = load(workOrderId);
        requireWorkOrderScope(user, wo);
        Instant now = clock.now();
        wo.cancel(user.userId(), reason, now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        // активный визит техника прерывается (#285); порт fulfillment опционален в ops-контекстах
        visitInterruptionPort.ifAvailable(port -> port.interruptActiveVisits(workOrderId));
        slaTimerPort.cancelAll(workOrderId);
        return toView(wo, null);
    }

    /** ASSIGNED → ACKNOWLEDGED; только назначенный TECHNICIAN; REACTION-таймер MET. */
    @Transactional
    public WorkOrderView acknowledge(UUID workOrderId) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        WorkOrder wo = load(workOrderId);
        wo.acknowledge(user.userId(), clock.now());
        workOrderRepository.save(wo);
        publishEvents(wo);
        slaTimerPort.markMet(workOrderId, SlaTimerPort.REACTION);
        return toView(wo, null);
    }

    /** ACKNOWLEDGED → EN_ROUTE; только назначенный TECHNICIAN. */
    @Transactional
    public WorkOrderView enRoute(UUID workOrderId) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        WorkOrder wo = load(workOrderId);
        wo.enRoute(user.userId(), clock.now());
        workOrderRepository.save(wo);
        publishEvents(wo);
        return toView(wo, null);
    }

    /** ACCEPTED → CLOSED; связанный инцидент → RESOLVED; таймеры отменяются. */
    @Transactional
    public WorkOrderView close(UUID workOrderId, CloseRequest request) {
        CurrentUser user = currentUserPort.requireRole(OPS_MANAGEMENT_ROLES.toArray(Role[]::new));
        WorkOrder wo = load(workOrderId);
        requireWorkOrderScope(user, wo);
        Instant now = clock.now();
        wo.close(user.userId(), request == null ? null : request.comment(), now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        slaTimerPort.cancelAll(workOrderId);
        if (wo.incidentId() != null) {
            incidentRepository.findById(wo.incidentId()).ifPresent(incident -> {
                incident.resolve(now);
                incidentRepository.save(incident);
            });
        }
        return toView(wo, null);
    }

    // ============================ запросы ============================

    @Transactional(readOnly = true)
    public WorkOrderView get(UUID workOrderId) {
        WorkOrder wo = load(workOrderId);
        requireReadScope(wo);
        return toView(wo, workOrderRepository.history(workOrderId));
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkOrderView> list(WorkOrderFilter filter, PageRequest pageRequest) {
        Optional<WorkOrderFilter> scoped = applyReadScope(filter);
        if (scoped.isEmpty()) {
            // скоуп роли ∩ фильтр запроса пуст (#80): чужая сеть/магазин даёт пустой список,
            // а не подменяется скоупом
            return new PageResponse<>(List.of(), pageRequest.page(), pageRequest.size(), 0, 0);
        }
        Page<WorkOrder> page = workOrderRepository.search(scoped.get(), pageRequest.toPageable());
        return new PageResponse<>(
                page.getContent().stream().map(wo -> toView(wo, null)).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryEntry> history(UUID workOrderId) {
        WorkOrder wo = load(workOrderId);
        requireReadScope(wo); // 404 для чужого/несуществующего (#288)
        return workOrderRepository.history(workOrderId);
    }

    // ==================== WorkOrderPort (fulfillment, flow) ====================

    @Override
    @Transactional
    public ru.storeops.core.ops.application.dto.WorkOrderSnapshot snapshot(UUID workOrderId) {
        WorkOrder wo = load(workOrderId);
        return new ru.storeops.core.ops.application.dto.WorkOrderSnapshot(
                wo.id(), wo.number(), wo.networkId(), wo.storeId(), wo.equipmentId(),
                wo.origin().name(), wo.incidentId(), wo.pmPlanId(), wo.title(), wo.status().name(),
                wo.priority().name(), wo.slaPolicyId(), wo.contractorId(), wo.technicianId(),
                wo.reactionDeadline(), wo.arrivalDeadline(), wo.resolutionDeadline(),
                wo.checklistTemplate(), wo.createdAt());
    }

    @Override
    @Transactional
    public void checkIn(UUID workOrderId, UUID technicianId) {
        WorkOrder wo = load(workOrderId);
        Instant now = clock.now();
        wo.checkIn(technicianId, now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        slaTimerPort.markMet(workOrderId, SlaTimerPort.ARRIVAL);
    }

    @Override
    @Transactional
    public void submit(UUID workOrderId, UUID technicianId, String comment) {
        submitInternal(workOrderId, technicianId, comment);
    }

    /** submit с комментарием (для контроллера fulfillment). */
    @Transactional
    public void submitInternal(UUID workOrderId, UUID technicianId, String comment) {
        WorkOrder wo = load(workOrderId);
        Instant now = clock.now();
        wo.submit(technicianId, comment, now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        slaTimerPort.markMet(workOrderId, SlaTimerPort.RESOLUTION);
    }

    @Override
    @Transactional
    public void accept(UUID workOrderId, UUID actorUserId) {
        WorkOrder wo = load(workOrderId);
        requireStoreDirector(actorUserId, wo.storeId());
        Instant now = clock.now();
        wo.accept(actorUserId, now);
        workOrderRepository.save(wo);
        publishEvents(wo);
    }

    @Override
    @Transactional
    public void reject(UUID workOrderId, UUID actorUserId, String reason) {
        WorkOrder wo = load(workOrderId);
        requireStoreDirector(actorUserId, wo.storeId());
        Instant now = clock.now();
        Deadlines deadlines = computeDeadlines(wo.slaPolicyId(), now);
        wo.reject(actorUserId, reason, deadlines.resolution(), now);
        workOrderRepository.save(wo);
        publishEvents(wo);
        if (deadlines.resolution() != null) {
            slaTimerPort.schedule(workOrderId,
                    List.of(new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, deadlines.resolution())));
        }
    }

    @Override
    @Transactional
    public void markSlaBreached(UUID workOrderId, String timerKind) {
        WorkOrder wo = load(workOrderId);
        wo.markSlaBreached(timerKind, clock.now());
        workOrderRepository.save(wo);
        publishEvents(wo);
    }

    @Override
    @Transactional
    public void markSlaEscalated(UUID workOrderId, String timerKind, int level) {
        WorkOrder wo = load(workOrderId);
        wo.markSlaEscalated(timerKind, level, clock.now());
        workOrderRepository.save(wo);
        publishEvents(wo);
    }

    // ============================ внутреннее ============================

    WorkOrder load(UUID workOrderId) {
        return workOrderRepository.findById(workOrderId)
                .orElseThrow(() -> NotFoundException.of("Наряд", workOrderId));
    }

    private void publishEvents(WorkOrder wo) {
        List<DomainEvent> events = new ArrayList<>(wo.pullDomainEvents());
        if (!events.isEmpty()) {
            eventPublisher.publish(events.toArray(DomainEvent[]::new));
        }
    }

    private void validateContractCoverage(UUID contractorId, UUID storeId) {
        if (!contractZoneLookupPort.contractCoversStore(contractorId, storeId)) {
            throw new AccessDeniedException(
                    "Подрядчик %s не имеет активного договора, покрывающего магазин".formatted(contractorId));
        }
    }

    /** CONTRACTOR_MANAGER: свой contractorId в теле (403 — ошибка клиента); наряды не своего
     *  подрядчика и NEW без подрядчика — 404 (подрядчику не видны, как requireReadScope). */
    private void requireContractorAssignScope(CurrentUser assigner, UUID requestedContractorId, WorkOrder wo) {
        if (!assigner.hasRole(Role.CONTRACTOR_MANAGER)) {
            return;
        }
        if (!assigner.isContractorUser() || !assigner.contractorId().equals(requestedContractorId)) {
            throw new AccessDeniedException("Подрядчик назначает только своих техников");
        }
        if (wo.contractorId() == null || !wo.contractorId().equals(assigner.contractorId())) {
            throw NotFoundException.of("Наряд", wo.id());
        }
    }

    private void validateTechnician(UUID technicianId, UUID contractorId) {
        if (technicianId == null) {
            return; // техника может назначить подрядчик позже (вне MVP-флоу API)
        }
        UserSnapshot technician = userLookupPort.findById(technicianId)
                .orElseThrow(() -> new DomainRuleViolationException("Техник %s не найден".formatted(technicianId)));
        boolean isTechnicianOfContractor = technician.isActive()
                && technician.roles() != null
                && technician.roles().contains(Role.TECHNICIAN.name())
                && contractorId.equals(technician.contractorId());
        if (!isTechnicianOfContractor) {
            throw new DomainRuleViolationException(
                    "Пользователь %s не является активным техником подрядчика".formatted(technicianId));
        }
    }

    UUID resolvePolicyIdByPriority(Priority priority) {
        return slaPolicyLookupPort.findByPriority(priority.name()).map(SlaPolicySnapshot::id).orElse(null);
    }

    private Deadlines computeDeadlines(UUID slaPolicyId, Instant from) {
        if (slaPolicyId == null) {
            return new Deadlines(null, null, null);
        }
        return slaPolicyLookupPort.findById(slaPolicyId)
                .map(policy -> new Deadlines(
                        from.plusSeconds(policy.reactionMinutes() * 60),
                        from.plusSeconds(policy.arrivalMinutes() * 60),
                        from.plusSeconds(policy.resolutionMinutes() * 60)))
                .orElse(new Deadlines(null, null, null));
    }

    private void scheduleTimers(UUID workOrderId, Deadlines deadlines) {
        if (deadlines.reaction() == null && deadlines.arrival() == null && deadlines.resolution() == null) {
            return;
        }
        List<SlaTimerPort.SlaTimerSpec> specs = new ArrayList<>();
        if (deadlines.reaction() != null) {
            specs.add(new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, deadlines.reaction()));
        }
        if (deadlines.arrival() != null) {
            specs.add(new SlaTimerPort.SlaTimerSpec(SlaTimerPort.ARRIVAL, deadlines.arrival()));
        }
        if (deadlines.resolution() != null) {
            specs.add(new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, deadlines.resolution()));
        }
        slaTimerPort.schedule(workOrderId, specs);
    }

    private void requireStoreDirector(UUID actorUserId, UUID storeId) {
        UserSnapshot user = userLookupPort.findById(actorUserId)
                .orElseThrow(() -> new AccessDeniedException("Приёмку выполняет директор магазина"));
        boolean directorOfStore = user.isActive()
                && user.roles() != null
                && user.roles().contains(Role.STORE_DIRECTOR.name())
                && storeId.equals(user.storeId());
        if (!directorOfStore) {
            throw new AccessDeniedException("Приёмку выполняет директор магазина");
        }
    }

    private void requireStoreInNetwork(UUID storeId, UUID networkId) {
        storeLookupPort.findById(storeId).ifPresent(store -> {
            if (!networkId.equals(store.networkId())) {
                throw new DomainRuleViolationException("Магазин не принадлежит сети плана");
            }
        });
    }

    /** Скоуп чтения — то же правило, что для любой команды над нарядом (#288), логика одна. */
    private void requireReadScope(WorkOrder wo) {
        requireWorkOrderScope(currentUserPort.require(), wo);
    }

    /**
     * Правило одно для всех команд над нарядом (#288): наряд вне скоупа инициатора
     * не существует (404, как в чтении, — не раскрываем наличие). Подрядчик видит только
     * свои наряды; внутреннему пользователю чужие сеть/магазин наряд недоступны.
     */
    private void requireWorkOrderScope(CurrentUser user, WorkOrder wo) {
        if (user.isContractorUser()) {
            if (!user.contractorId().equals(wo.contractorId())) {
                // чужой наряд подрядчика скрыт (404), а не 403 — не раскрываем существование
                throw NotFoundException.of("Наряд", wo.id());
            }
            return;
        }
        if (user.networkId() != null && !user.networkId().equals(wo.networkId())) {
            throw NotFoundException.of("Наряд", wo.id());
        }
        if (user.storeId() != null && !user.storeId().equals(wo.storeId())) {
            throw NotFoundException.of("Наряд", wo.id());
        }
    }

    /**
     * Скоуп чтения ∩ фильтр запроса. Пустой Optional — пересечение пусто (#80): фильтр,
     * указывающий на чужую скоупу сеть/магазин, даёт пустой список, а не подменяется скоупом.
     */
    private Optional<WorkOrderFilter> applyReadScope(WorkOrderFilter filter) {
        CurrentUser user = currentUserPort.require();
        if (user.isContractorUser()) {
            // подрядчик видит только свои наряды — перекрывает любые фильтры запроса
            return Optional.of(new WorkOrderFilter(filter.status(), filter.origin(), filter.networkId(), filter.storeId(),
                    filter.equipmentId(), user.contractorId(), filter.technicianId(), filter.priority(),
                    filter.overdueOnly(), filter.q()));
        }
        if (intersectsEmpty(user.networkId(), filter.networkId())
                || intersectsEmpty(user.storeId(), filter.storeId())) {
            return Optional.empty();
        }
        UUID networkId = user.networkId() != null ? user.networkId() : filter.networkId();
        UUID storeId = user.storeId() != null ? user.storeId() : filter.storeId();
        return Optional.of(new WorkOrderFilter(filter.status(), filter.origin(), networkId, storeId,
                filter.equipmentId(), filter.contractorId(), filter.technicianId(), filter.priority(),
                filter.overdueOnly(), filter.q()));
    }

    /** true — скоуп задан и фильтр указывает на другой скоуп-объект (пересечение пусто). */
    private boolean intersectsEmpty(UUID scoped, UUID requested) {
        return scoped != null && requested != null && !scoped.equals(requested);
    }

    WorkOrderView toView(WorkOrder wo, List<StatusHistoryEntry> history) {
        String storeName = storeLookupPort.findById(wo.storeId()).map(s -> s.name()).orElse(null);
        String technicianName = wo.technicianId() == null ? null
                : userLookupPort.findById(wo.technicianId()).map(u -> u.fullName()).orElse(null);
        // имя подрядчика — published-language порт contracting (может отсутствовать в ops-тестах)
        String contractorName = wo.contractorId() == null ? null
                : contractorLookupPort.stream()
                        .findFirst()
                        .flatMap(port -> port.findNameById(wo.contractorId()))
                        .orElse(null);
        // акт и агрегаты соседних контекстов отдаются только в детальном виде (history != null)
        // через порты; в контекстах без fulfillment/flow порта нет — поля останутся null
        boolean detail = history != null;
        ActSnapshot act = detail
                ? actLookupPort.stream()
                        .findFirst()
                        .flatMap(port -> port.findByWorkOrderId(wo.id()))
                        .orElse(null)
                : null;
        List<SlaTimerSnapshot> slaTimers = detail
                ? slaTimerLookupPort.stream()
                        .findFirst()
                        .map(port -> port.findByWorkOrderId(wo.id()))
                        .orElse(null)
                : null;
        List<VisitSnapshot> visits = null;
        List<PartConsumptionSnapshot> parts = null;
        List<AcceptanceSnapshot> acceptances = null;
        List<AttachmentSnapshot> attachments = null;
        if (detail) {
            WorkOrderAggregateLookupPort port = aggregateLookupPort.stream().findFirst().orElse(null);
            if (port != null) {
                visits = port.visits(wo.id());
                parts = port.parts(wo.id());
                acceptances = port.acceptances(wo.id());
                attachments = port.attachments(wo.id());
            }
        }
        // имена пользователей для read-model (#79): создатель, актёры истории, решения приёмок;
        // неизвестные id остаются null — фронт показывает исходный идентификатор
        Map<UUID, String> userNames = userLookupPort.findNamesByIds(userIdsForView(wo, history, acceptances));
        String createdByName = wo.createdBy() == null ? null : userNames.get(wo.createdBy());
        List<StatusHistoryEntry> enrichedHistory = history == null ? null
                : history.stream()
                        .map(h -> new StatusHistoryEntry(h.id(), h.fromStatus(), h.toStatus(), h.actorUserId(),
                                h.comment(), h.occurredAt(),
                                h.actorUserId() == null ? null : userNames.get(h.actorUserId())))
                        .toList();
        List<AcceptanceSnapshot> enrichedAcceptances = acceptances == null ? null
                : acceptances.stream()
                        .map(a -> new AcceptanceSnapshot(a.id(), a.workOrderId(), a.decision(), a.comment(),
                                a.decidedBy(), a.decidedAt(),
                                a.decidedBy() == null ? null : userNames.get(a.decidedBy())))
                        .toList();
        return new WorkOrderView(wo.id(), wo.number(), wo.networkId(), wo.storeId(), storeName,
                wo.equipmentId(), wo.origin().name(), wo.incidentId(), wo.pmPlanId(), wo.title(),
                wo.description(), wo.priority().name(), wo.slaPolicyId(), wo.status().name(),
                wo.contractorId(), contractorName, wo.technicianId(), technicianName,
                wo.plannedWindowFrom(), wo.plannedWindowTo(), wo.reactionDeadline(), wo.arrivalDeadline(),
                wo.resolutionDeadline(), wo.reactionBreached(), wo.arrivalBreached(), wo.resolutionBreached(),
                wo.cancelReason(), wo.createdBy(), createdByName, wo.createdAt(), wo.acceptedAt(), wo.closedAt(),
                wo.checklistTemplate(), enrichedHistory, act, slaTimers, visits, parts, enrichedAcceptances,
                attachments);
    }

    /** Все id пользователей, фигурирующие в детальном виде (без null, дубликаты схлопнуты). */
    private Set<UUID> userIdsForView(WorkOrder wo, List<StatusHistoryEntry> history,
                                     List<AcceptanceSnapshot> acceptances) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (wo.createdBy() != null) {
            ids.add(wo.createdBy());
        }
        if (history != null) {
            history.stream().map(StatusHistoryEntry::actorUserId).filter(Objects::nonNull).forEach(ids::add);
        }
        if (acceptances != null) {
            acceptances.stream().map(AcceptanceSnapshot::decidedBy).filter(Objects::nonNull).forEach(ids::add);
        }
        return ids;
    }

    private record Deadlines(Instant reaction, Instant arrival, Instant resolution) {
    }
}
