package ru.storeops.core.ops.infrastructure.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.ops.domain.StatusChange;
import ru.storeops.core.ops.domain.StatusHistoryEntry;
import ru.storeops.core.ops.domain.WorkOrder;
import ru.storeops.core.ops.domain.WorkOrderFilter;
import ru.storeops.core.ops.domain.WorkOrderOrigin;
import ru.storeops.core.ops.domain.WorkOrderRepository;
import ru.storeops.core.ops.domain.WorkOrderStatus;

/**
 * Адаптер WorkOrderRepository: агрегат восстанавливается из work_order + wo_status_history;
 * при сохранении дописываются только новые записи истории (append-only, по разности длин).
 */
@Repository
@Transactional
public class WorkOrderRepositoryAdapter implements WorkOrderRepository {

    static final List<String> TERMINAL_STATUSES = List.of(
            WorkOrderStatus.CLOSED.name(), WorkOrderStatus.CANCELLED.name());

    private final WorkOrderJpaRepository jpa;
    private final WoStatusHistoryJpaRepository historyJpa;

    public WorkOrderRepositoryAdapter(WorkOrderJpaRepository jpa, WoStatusHistoryJpaRepository historyJpa) {
        this.jpa = jpa;
        this.historyJpa = historyJpa;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkOrder> findById(UUID id) {
        return jpa.findById(id).map(this::toDomain);
    }

    @Override
    public WorkOrder save(WorkOrder workOrder) {
        WorkOrderEntity entity = jpa.findById(workOrder.id()).orElse(null);
        if (entity == null) {
            entity = new WorkOrderEntity();
        }
        entity.apply(workOrder.id(), workOrder.number(), workOrder.networkId(), workOrder.storeId(),
                workOrder.equipmentId(), workOrder.origin().name(), workOrder.incidentId(), workOrder.pmPlanId(),
                workOrder.title(), workOrder.description(), workOrder.priority().name(), workOrder.slaPolicyId(),
                workOrder.status().name(), workOrder.contractorId(), workOrder.technicianId(),
                workOrder.plannedWindowFrom(), workOrder.plannedWindowTo(), workOrder.reactionDeadline(),
                workOrder.arrivalDeadline(), workOrder.resolutionDeadline(), workOrder.reactionBreached(),
                workOrder.arrivalBreached(), workOrder.resolutionBreached(), workOrder.cancelReason(),
                workOrder.createdBy(), workOrder.createdAt(), workOrder.updatedAt(), workOrder.acceptedAt(),
                workOrder.closedAt(), workOrder.checklistTemplate());
        jpa.save(entity);

        appendNewHistoryEntries(workOrder);
        return workOrder;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkOrder> findByIncidentId(UUID incidentId) {
        return jpa.findByIncidentId(incidentId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkOrder> findActiveByPlanAndStore(UUID pmPlanId, UUID storeId) {
        return jpa.findByPmPlanIdAndStoreIdAndStatusNotIn(pmPlanId, storeId, TERMINAL_STATUSES)
                .stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<WorkOrder> search(WorkOrderFilter filter, Pageable pageable) {
        return jpa.findAll(toSpecification(filter), pageable).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StatusHistoryEntry> history(UUID workOrderId) {
        return historyJpa.findByWorkOrderIdOrderByOccurredAtAscIdAsc(workOrderId).stream()
                .map(WorkOrderRepositoryAdapter::toHistoryEntry)
                .toList();
    }

    // ============================ внутреннее ============================

    private void appendNewHistoryEntries(WorkOrder workOrder) {
        long stored = historyJpa.countByWorkOrderId(workOrder.id());
        List<StatusChange> domainHistory = workOrder.history();
        for (int i = (int) stored; i < domainHistory.size(); i++) {
            StatusChange change = domainHistory.get(i);
            historyJpa.save(WoStatusHistoryEntity.of(workOrder.id(),
                    change.from() == null ? null : change.from().name(),
                    change.to().name(), change.actorUserId(), change.comment(), change.at()));
        }
    }

    private WorkOrder toDomain(WorkOrderEntity entity) {
        List<StatusChange> history = historyJpa
                .findByWorkOrderIdOrderByOccurredAtAscIdAsc(entity.id()).stream()
                .map(row -> new StatusChange(
                        row.fromStatus() == null ? null : Enum.valueOf(WorkOrderStatus.class, row.fromStatus()),
                        Enum.valueOf(WorkOrderStatus.class, row.toStatus()),
                        row.actorUserId(), row.comment(), row.occurredAt()))
                .toList();
        return WorkOrder.rehydrate(entity.id(), entity.number(), entity.networkId(), entity.storeId(),
                entity.equipmentId(), Enum.valueOf(WorkOrderOrigin.class, entity.origin()),
                entity.incidentId(), entity.pmPlanId(), entity.title(), entity.description(),
                Enum.valueOf(Priority.class, entity.priority()), entity.slaPolicyId(),
                Enum.valueOf(WorkOrderStatus.class, entity.status()), entity.contractorId(), entity.technicianId(),
                entity.plannedWindowFrom(), entity.plannedWindowTo(), entity.reactionDeadline(),
                entity.arrivalDeadline(), entity.resolutionDeadline(), entity.reactionBreached(),
                entity.arrivalBreached(), entity.resolutionBreached(), entity.cancelReason(),
                entity.createdBy(), entity.createdAt(), entity.updatedAt(), entity.acceptedAt(),
                entity.closedAt(), entity.checklistTemplate(), history);
    }

    private static StatusHistoryEntry toHistoryEntry(WoStatusHistoryEntity row) {
        return new StatusHistoryEntry(row.id(),
                row.fromStatus() == null ? null : Enum.valueOf(WorkOrderStatus.class, row.fromStatus()),
                Enum.valueOf(WorkOrderStatus.class, row.toStatus()),
                row.actorUserId(), row.comment(), row.occurredAt());
    }

    private static Specification<WorkOrderEntity> toSpecification(WorkOrderFilter filter) {
        Specification<WorkOrderEntity> spec = (root, query, cb) -> cb.conjunction();
        if (filter.status() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.status().name()));
        }
        if (filter.origin() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("origin"), filter.origin().name()));
        }
        if (filter.networkId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("networkId"), filter.networkId()));
        }
        if (filter.storeId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("storeId"), filter.storeId()));
        }
        if (filter.equipmentId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("equipmentId"), filter.equipmentId()));
        }
        if (filter.contractorId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("contractorId"), filter.contractorId()));
        }
        if (filter.technicianId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("technicianId"), filter.technicianId()));
        }
        if (filter.priority() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("priority"), filter.priority().name()));
        }
        if (filter.overdueOnly()) {
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.isTrue(root.get("reactionBreached")),
                    cb.isTrue(root.get("arrivalBreached")),
                    cb.isTrue(root.get("resolutionBreached"))));
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            String like = "%" + filter.q().toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("number")), like),
                    cb.like(cb.lower(root.get("title")), like)));
        }
        return spec;
    }
}
