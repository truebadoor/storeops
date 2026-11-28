package ru.storeops.core.ops.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.identity.application.port.UserLookupPort;
import ru.storeops.core.ops.application.dto.CancelRequest;
import ru.storeops.core.ops.application.dto.IncidentCreateRequest;
import ru.storeops.core.ops.application.dto.IncidentView;
import ru.storeops.core.ops.application.port.VisitInterruptionPort;
import ru.storeops.core.ops.application.port.WorkOrderNumberPort;
import ru.storeops.core.ops.domain.Incident;
import ru.storeops.core.ops.domain.IncidentFilter;
import ru.storeops.core.ops.domain.IncidentRepository;
import ru.storeops.core.ops.domain.IncidentSource;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.ops.domain.WorkOrder;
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
 * Use cases инцидентов: регистрация (source=MANUAL) с авто-созданием наряда
 * origin=INCIDENT в одной транзакции; отмена с каскадом на наряд в NEW/ASSIGNED.
 */
@Service
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final WorkOrderRepository workOrderRepository;
    private final WorkOrderNumberPort numberPort;
    private final StoreLookupPort storeLookupPort;
    private final SlaPolicyLookupPort slaPolicyLookupPort;
    private final SlaTimerPort slaTimerPort;
    private final UserLookupPort userLookupPort;
    private final VisitInterruptionPort visitInterruptionPort;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher eventPublisher;

    public IncidentService(IncidentRepository incidentRepository,
                           WorkOrderRepository workOrderRepository,
                           WorkOrderNumberPort numberPort,
                           StoreLookupPort storeLookupPort,
                           SlaPolicyLookupPort slaPolicyLookupPort,
                           SlaTimerPort slaTimerPort,
                           UserLookupPort userLookupPort,
                           VisitInterruptionPort visitInterruptionPort,
                           CurrentUserPort currentUserPort,
                           ClockPort clock,
                           EventPublisher eventPublisher) {
        this.incidentRepository = incidentRepository;
        this.workOrderRepository = workOrderRepository;
        this.numberPort = numberPort;
        this.storeLookupPort = storeLookupPort;
        this.slaPolicyLookupPort = slaPolicyLookupPort;
        this.slaTimerPort = slaTimerPort;
        this.userLookupPort = userLookupPort;
        this.visitInterruptionPort = visitInterruptionPort;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Регистрация инцидента: дедлайны SLA назначаются позже (при assign), политика
     * фиксируется на наряде по приоритету инцидента. Создаёт наряд origin=INCIDENT.
     */
    @Transactional
    public IncidentView create(IncidentCreateRequest request) {
        CurrentUser user = currentUserPort.requireRole(
                Role.DISPATCHER, Role.ADMIN, Role.NETWORK_MANAGER, Role.STORE_DIRECTOR);
        Instant now = clock.now();
        Priority priority = EnumParser.parse(Priority.class, request.priority(), "priority");

        StoreSnapshot store = storeLookupPort.findById(request.storeId())
                .orElseThrow(() -> NotFoundException.of("Магазин", request.storeId()));
        requireCreateScope(user, store);

        UUID slaPolicyId = slaPolicyLookupPort.findByPriority(priority.name())
                .map(SlaPolicySnapshot::id).orElse(null);

        Incident incident = Incident.register(UUID.randomUUID(), store.networkId(), store.id(),
                request.equipmentId(), null, IncidentSource.MANUAL, request.category(), priority,
                request.description(), user.userId(), now);
        incidentRepository.save(incident);

        WorkOrder wo = WorkOrder.createNew(UUID.randomUUID(), numberPort.next(), store.networkId(),
                store.id(), request.equipmentId(), WorkOrderOrigin.INCIDENT, incident.id(), null,
                "Инцидент: " + request.category(), request.description(), priority, slaPolicyId,
                user.userId(), java.util.List.of(), now);
        workOrderRepository.save(wo);

        eventPublisher.publish(concat(incident.pullDomainEvents(), wo.pullDomainEvents()));
        return toView(incident, wo.id(), nameOf(incident.registeredBy()));
    }

    /** Отмена инцидента; связанный наряд в NEW|ASSIGNED отменяется, иначе — 409. */
    @Transactional
    public IncidentView cancel(UUID incidentId, CancelRequest request) {
        CurrentUser user = currentUserPort.requireRole(Role.DISPATCHER, Role.ADMIN);
        Instant now = clock.now();
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> NotFoundException.of("Инцидент", incidentId));

        WorkOrder wo = workOrderRepository.findByIncidentId(incidentId).orElse(null);
        if (wo != null && wo.status() != WorkOrderStatus.NEW && wo.status() != WorkOrderStatus.ASSIGNED) {
            throw new DomainRuleViolationException(
                    "Отмена инцидента недоступна: связанный наряд уже в статусе %s".formatted(wo.status()));
        }
        incident.cancel(user.userId(), now);
        incidentRepository.save(incident);
        if (wo != null) {
            wo.cancel(user.userId(), "Инцидент отменён: " + request.reason(), now);
            workOrderRepository.save(wo);
            visitInterruptionPort.interruptActiveVisits(wo.id()); // активный визит прерывается (#285)
            slaTimerPort.cancelAll(wo.id());
            eventPublisher.publish(concat(incident.pullDomainEvents(), wo.pullDomainEvents()));
        } else {
            eventPublisher.publish(incident.pullDomainEvents().toArray(DomainEvent[]::new));
        }
        return toView(incident, wo == null ? null : wo.id(), nameOf(incident.registeredBy()));
    }

    @Transactional(readOnly = true)
    public IncidentView get(UUID incidentId) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> NotFoundException.of("Инцидент", incidentId));
        requireReadScope(incident.networkId(), incident.storeId());
        return toView(incident,
                workOrderRepository.findByIncidentId(incidentId).map(WorkOrder::id).orElse(null),
                nameOf(incident.registeredBy()));
    }

    @Transactional(readOnly = true)
    public PageResponse<IncidentView> list(IncidentFilter filter, PageRequest pageRequest) {
        IncidentFilter scoped = applyReadScope(filter);
        Page<Incident> page = incidentRepository.search(scoped, pageRequest.toPageable());
        Map<UUID, String> names = userLookupPort.findNamesByIds(page.getContent().stream()
                .map(Incident::registeredBy).filter(Objects::nonNull).toList());
        return new PageResponse<>(
                page.getContent().stream().map(incident -> toView(incident,
                        workOrderRepository.findByIncidentId(incident.id()).map(WorkOrder::id).orElse(null),
                        incident.registeredBy() == null ? null : names.get(incident.registeredBy()))).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    // ============================ внутреннее ============================

    private void requireCreateScope(CurrentUser user, StoreSnapshot store) {
        if (user.hasRole(Role.STORE_DIRECTOR) && user.storeId() != null && !user.storeId().equals(store.id())) {
            throw new AccessDeniedException("Директор магазина регистрирует инциденты только своего магазина");
        }
        if (user.networkId() != null && !user.networkId().equals(store.networkId())) {
            throw new AccessDeniedException("Инцидент вне сети пользователя");
        }
    }

    private void requireReadScope(UUID incidentNetworkId, UUID incidentStoreId) {
        CurrentUser user = currentUserPort.require();
        if (user.isContractorUser()) {
            // скоуп подрядчика по зонам договоров в MVP не реализован — см. отчёт
            throw new AccessDeniedException("Списки инцидентов доступны внутренним пользователям");
        }
        if (user.networkId() != null && !user.networkId().equals(incidentNetworkId)) {
            throw NotFoundException.of("Инцидент", incidentNetworkId);
        }
        if (user.storeId() != null && !user.storeId().equals(incidentStoreId)) {
            throw NotFoundException.of("Инцидент", incidentStoreId);
        }
    }

    private IncidentFilter applyReadScope(IncidentFilter filter) {
        CurrentUser user = currentUserPort.require();
        if (user.isContractorUser()) {
            throw new AccessDeniedException("Списки инцидентов доступны внутренним пользователям");
        }
        UUID networkId = user.networkId() != null ? user.networkId() : filter.networkId();
        UUID storeId = user.storeId() != null ? user.storeId() : filter.storeId();
        return new IncidentFilter(networkId, storeId, filter.status(), filter.priority(), filter.q());
    }

    private IncidentView toView(Incident incident, UUID workOrderId, String registeredByName) {
        return new IncidentView(incident.id(), incident.networkId(), incident.storeId(), incident.equipmentId(),
                incident.sensorId(), incident.source().name(), incident.category(), incident.priority().name(),
                incident.description(), incident.status().name(), workOrderId, incident.registeredBy(),
                registeredByName, incident.registeredAt(), incident.resolvedAt());
    }

    /** Имя регистратора для read-model (#205); null — авто-инциденты и пользователи вне справочника. */
    private String nameOf(UUID userId) {
        return userId == null ? null : userLookupPort.findNamesByIds(List.of(userId)).get(userId);
    }

    private DomainEvent[] concat(java.util.List<DomainEvent> first, java.util.List<DomainEvent> second) {
        java.util.List<DomainEvent> all = new java.util.ArrayList<>(first);
        all.addAll(second);
        return all.toArray(DomainEvent[]::new);
    }
}
