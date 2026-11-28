package ru.storeops.core.ops.application.port;

import java.util.UUID;

/**
 * Consumer-side port (ops) to the fulfillment context: прерывание активных визитов наряда
 * при переназначении/отмене до сдачи (#285) — визит прежнего техника получает INTERRUPTED.
 * Implemented by fulfillment.infrastructure; optional in contexts without fulfillment
 * (ObjectProvider) — см. ActLookupPort.
 */
public interface VisitInterruptionPort {

    /** Прерывает все активные (IN_PROGRESS) визиты наряда: INTERRUPTED, checkout_at = now. */
    void interruptActiveVisits(UUID workOrderId);
}
