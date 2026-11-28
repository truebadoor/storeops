package ru.storeops.core.ops.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт репозитория нарядов (domain layer); адаптер — infrastructure.persistence. */
public interface WorkOrderRepository {

    Optional<WorkOrder> findById(UUID id);

    /** Сохраняет агрегат и дописывает новые записи истории (append-only). */
    WorkOrder save(WorkOrder workOrder);

    Optional<WorkOrder> findByIncidentId(UUID incidentId);

    /** Активные (не CLOSED/CANCELLED) наряды по плану и магазину — правило «один активный
     *  наряд на пару» (#294); список — база может содержать дубли «старых данных». */
    List<WorkOrder> findActiveByPlanAndStore(UUID pmPlanId, UUID storeId);

    Page<WorkOrder> search(WorkOrderFilter filter, Pageable pageable);

    /** Полная история статусов с БД-идентификаторами (для API). */
    List<StatusHistoryEntry> history(UUID workOrderId);
}
