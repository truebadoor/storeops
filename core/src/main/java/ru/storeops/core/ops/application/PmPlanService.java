package ru.storeops.core.ops.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;
import ru.storeops.core.ops.application.dto.GenerateRequest;
import ru.storeops.core.ops.application.dto.PmPlanUpsertRequest;
import ru.storeops.core.ops.application.dto.PmPlanView;
import ru.storeops.core.ops.application.dto.WorkOrderView;
import ru.storeops.core.ops.application.port.NetworkStoresLookupPort;
import ru.storeops.core.ops.application.port.PmGenerationPort;
import ru.storeops.core.ops.application.port.WorkOrderNumberPort;
import ru.storeops.core.ops.domain.PmPlan;
import ru.storeops.core.ops.domain.PmPlanFilter;
import ru.storeops.core.ops.domain.PmPlanKind;
import ru.storeops.core.ops.domain.PmPlanRepository;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.ops.domain.WorkOrder;
import ru.storeops.core.ops.domain.WorkOrderOrigin;
import ru.storeops.core.ops.domain.WorkOrderRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases ППР-планов и генерация нарядов (origin=PM). Идемпотентность: один
 * активный (не CLOSED/CANCELLED) наряд на (pm_plan_id, store_id); повторный
 * generate возвращает существующие и создаёт недостающие. Также реализует
 * {@link PmGenerationPort} для flow-шедулера.
 */
@Service
public class PmPlanService implements PmGenerationPort {

    private final PmPlanRepository pmPlanRepository;
    private final WorkOrderRepository workOrderRepository;
    private final WorkOrderNumberPort numberPort;
    private final NetworkStoresLookupPort networkStoresLookupPort;
    private final SlaPolicyLookupPort slaPolicyLookupPort;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher eventPublisher;

    public PmPlanService(PmPlanRepository pmPlanRepository,
                         WorkOrderRepository workOrderRepository,
                         WorkOrderNumberPort numberPort,
                         NetworkStoresLookupPort networkStoresLookupPort,
                         SlaPolicyLookupPort slaPolicyLookupPort,
                         CurrentUserPort currentUserPort,
                         ClockPort clock,
                         EventPublisher eventPublisher) {
        this.pmPlanRepository = pmPlanRepository;
        this.workOrderRepository = workOrderRepository;
        this.numberPort = numberPort;
        this.networkStoresLookupPort = networkStoresLookupPort;
        this.slaPolicyLookupPort = slaPolicyLookupPort;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    // ============================ команды ============================

    @Transactional
    public PmPlanView create(PmPlanUpsertRequest request) {
        currentUserPort.requireRole(Role.DISPATCHER, Role.ADMIN, Role.OPERATIONS_HEAD);
        PmPlan plan = PmPlan.create(UUID.randomUUID(), request.networkId(), request.name(),
                EnumParser.parse(PmPlanKind.class, request.kind(), "kind"),
                request.equipmentKind(), request.description(),
                request.durationHours() == null ? 2 : request.durationHours(),
                validatedSlaPolicyId(request.slaPolicyId()), request.checklistTemplate(),
                request.nextDueAt(), currentUserPort.require().userId(), clock.now());
        pmPlanRepository.save(plan);
        return toView(plan);
    }

    @Transactional
    public PmPlanView update(UUID planId, PmPlanUpsertRequest request) {
        CurrentUser user = currentUserPort.requireRole(Role.DISPATCHER, Role.ADMIN, Role.OPERATIONS_HEAD);
        PmPlan plan = loadInScope(planId, user);
        if (user.networkId() != null && !user.networkId().equals(request.networkId())) {
            // сеть плана в теле ≠ сеть инициатора — 404, как за чужой план (#296)
            throw NotFoundException.of("План ППР", planId);
        }
        plan.update(request.name(), EnumParser.parse(PmPlanKind.class, request.kind(), "kind"),
                request.equipmentKind(), request.description(),
                request.durationHours() == null ? 2 : request.durationHours(),
                validatedSlaPolicyId(request.slaPolicyId()), request.checklistTemplate(),
                request.nextDueAt(), clock.now());
        pmPlanRepository.save(plan);
        return toView(plan);
    }

    @Transactional
    public PmPlanView archive(UUID planId) {
        CurrentUser user = currentUserPort.requireRole(Role.DISPATCHER, Role.ADMIN, Role.OPERATIONS_HEAD);
        PmPlan plan = loadInScope(planId, user);
        plan.archive(clock.now());
        pmPlanRepository.save(plan);
        return toView(plan);
    }

    /**
     * Ручная генерация нарядов ППР по плану. Пустые storeIds = все активные магазины
     * сети плана. Дедлайны SLA — при assign (если у плана задан slaPolicyId — по нему).
     */
    @Transactional
    public List<WorkOrderView> generate(UUID planId, GenerateRequest request) {
        CurrentUser user = currentUserPort.requireRole(Role.DISPATCHER, Role.ADMIN, Role.OPERATIONS_HEAD);
        PmPlan plan = loadInScope(planId, user);
        if (!plan.isActive()) {
            throw new DomainRuleViolationException("План архивирован — генерация недоступна");
        }
        List<UUID> storeIds = request.storeIds() == null || request.storeIds().isEmpty()
                ? networkStoresLookupPort.findActiveStoreIds(plan.networkId())
                : request.storeIds();
        return generateForStores(plan, storeIds, request.plannedWindowFrom(), request.plannedWindowTo())
                .stream().map(wo -> toWorkOrderView(wo)).toList();
    }

    /** PmGenerationPort: планы с next_due_at <= now; окно следующей генерации сдвигается. */
    @Override
    @Transactional
    public int generateDue() {
        Instant now = clock.now();
        List<PmPlan> due = pmPlanRepository.findDue(now);
        int created = 0;
        for (PmPlan plan : due) {
            List<WorkOrder> generated = generateForStores(plan,
                    networkStoresLookupPort.findActiveStoreIds(plan.networkId()), null, null);
            created += generated.size();
            plan.advanceNextDueAt(now);
            pmPlanRepository.save(plan);
        }
        return created;
    }

    // ============================ запросы ============================

    @Transactional(readOnly = true)
    public PmPlanView get(UUID planId) {
        return toView(loadInScope(planId, currentUserPort.require()));
    }

    @Transactional(readOnly = true)
    public PageResponse<PmPlanView> list(PmPlanFilter filter, PageRequest pageRequest) {
        CurrentUser user = currentUserPort.require();
        PmPlanFilter scoped = user.networkId() != null
                ? new PmPlanFilter(user.networkId(), filter.isActive(), filter.kind())
                : filter;
        Page<PmPlan> page = pmPlanRepository.search(scoped, pageRequest.toPageable());
        return new PageResponse<>(
                page.getContent().stream().map(this::toView).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    // ============================ внутреннее ============================

    private List<WorkOrder> generateForStores(PmPlan plan, List<UUID> storeIds,
                                              Instant plannedWindowFrom, Instant plannedWindowTo) {
        Instant now = clock.now();
        UUID slaPolicyId = plan.slaPolicyId() != null ? plan.slaPolicyId()
                : slaPolicyLookupPort.findByPriority(Priority.MEDIUM.name())
                        .map(SlaPolicySnapshot::id).orElse(null);
        List<WorkOrder> result = new ArrayList<>();
        List<WorkOrder> created = new ArrayList<>();
        for (UUID storeId : storeIds) {
            // идемпотентность: активный (не CLOSED/CANCELLED) наряд на (plan, store);
            // дубли «старых данных» не роняют generate — возвращаем все, новый не создаём (#294)
            List<WorkOrder> existing = workOrderRepository.findActiveByPlanAndStore(plan.id(), storeId);
            if (!existing.isEmpty()) {
                result.addAll(existing);
                continue;
            }
            WorkOrder wo = WorkOrder.createNew(UUID.randomUUID(), numberPort.next(), plan.networkId(),
                    storeId, null, WorkOrderOrigin.PM, null, plan.id(), plan.name(), plan.description(),
                    Priority.MEDIUM, slaPolicyId, plan.createdBy(), plan.checklistTemplate(), now);
            wo.assignPlannedWindow(plannedWindowFrom, plannedWindowTo);
            workOrderRepository.save(wo);
            result.add(wo);
            created.add(wo);
        }
        if (!created.isEmpty()) {
            eventPublisher.publish(pmGeneratedEvent(plan, created));
        }
        return result;
    }

    private DomainEvent pmGeneratedEvent(PmPlan plan, List<WorkOrder> created) {
        var payload = new java.util.HashMap<String, Object>();
        payload.put("planId", plan.id().toString());
        payload.put("networkId", plan.networkId().toString());
        payload.put("workOrderIds", created.stream().map(wo -> wo.id().toString()).toList());
        payload.put("storeIds", created.stream().map(wo -> wo.storeId().toString()).toList());
        return new DomainEvent(UUID.randomUUID(), clock.now(), "pm_plan", plan.id(), "pm.generated", payload);
    }

    private UUID validatedSlaPolicyId(UUID slaPolicyId) {
        if (slaPolicyId == null) {
            return null;
        }
        slaPolicyLookupPort.findById(slaPolicyId)
                .orElseThrow(() -> NotFoundException.of("SLA-политика", slaPolicyId));
        return slaPolicyId;
    }

    private PmPlan load(UUID planId) {
        return pmPlanRepository.findById(planId)
                .orElseThrow(() -> NotFoundException.of("План ППР", planId));
    }

    /** План сети инициатора: при заданном networkId пользователя план чужой сети
     *  скрыт (404) — не раскрываем существование (#296). */
    private PmPlan loadInScope(UUID planId, CurrentUser user) {
        PmPlan plan = load(planId);
        if (user.networkId() != null && !user.networkId().equals(plan.networkId())) {
            throw NotFoundException.of("План ППР", planId);
        }
        return plan;
    }

    private PmPlanView toView(PmPlan plan) {
        return new PmPlanView(plan.id(), plan.networkId(), plan.name(), plan.kind().name(),
                plan.equipmentKind(), plan.description(), plan.durationHours(), plan.slaPolicyId(),
                plan.checklistTemplate(), plan.isActive(), plan.nextDueAt(), plan.createdBy(), plan.createdAt());
    }

    private WorkOrderView toWorkOrderView(WorkOrder wo) {
        return new WorkOrderView(wo.id(), wo.number(), wo.networkId(), wo.storeId(), null,
                wo.equipmentId(), wo.origin().name(), wo.incidentId(), wo.pmPlanId(), wo.title(),
                wo.description(), wo.priority().name(), wo.slaPolicyId(), wo.status().name(),
                wo.contractorId(), null, wo.technicianId(), null,
                wo.plannedWindowFrom(), wo.plannedWindowTo(), wo.reactionDeadline(), wo.arrivalDeadline(),
                wo.resolutionDeadline(), wo.reactionBreached(), wo.arrivalBreached(), wo.resolutionBreached(),
                wo.cancelReason(), wo.createdBy(), null, wo.createdAt(), wo.acceptedAt(), wo.closedAt(),
                wo.checklistTemplate(), null, null, null, null, null, null, null);
    }
}
