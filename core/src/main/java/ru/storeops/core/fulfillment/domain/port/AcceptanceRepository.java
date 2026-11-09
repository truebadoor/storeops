package ru.storeops.core.fulfillment.domain.port;

import java.util.List;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Acceptance;

/** Repository port for acceptance decisions (history — several per work order after reopen). */
public interface AcceptanceRepository {

    Acceptance save(Acceptance acceptance);

    /** Chronological by decision time. */
    List<Acceptance> findByWorkOrderId(UUID workOrderId);
}
