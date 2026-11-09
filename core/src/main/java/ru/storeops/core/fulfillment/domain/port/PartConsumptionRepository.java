package ru.storeops.core.fulfillment.domain.port;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.PartConsumption;

/** Repository port for part consumption records. */
public interface PartConsumptionRepository {

    PartConsumption save(PartConsumption part);

    Optional<PartConsumption> findById(UUID id);

    void deleteById(UUID id);
}
