package ru.storeops.core.ops.application.port;

import java.util.List;
import java.util.UUID;

/**
 * Порт (consumer side, ops) к directory: идентификаторы АКТИВНЫХ магазинов сети —
 * для генерации нарядов ППР по всей сети плана. Реализацию даёт directory-агент;
 * в тестах — фейк (см. отчёт координатору).
 */
public interface NetworkStoresLookupPort {

    List<UUID> findActiveStoreIds(UUID networkId);
}
