package ru.storeops.core.ops.application.port;

import java.util.UUID;

/**
 * Порт (consumer side, ops) к contracting: активный договор подрядчика покрывает
 * магазин (сеть договора + зона магазина). Реализацию даёт contracting-агент;
 * в тестах — фейк. Без адаптера назначение нарядов недоступно (см. отчёт координатору).
 */
public interface ContractZoneLookupPort {

    /** true, если у подрядчика есть АКТИВНЫЙ договор в сети магазина, покрывающий зону магазина. */
    boolean contractCoversStore(UUID contractorId, UUID storeId);
}
