package ru.storeops.core.contracting.application.port;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;

/** Port to the contracting context: SLA policy lookup by id or priority. */
public interface SlaPolicyLookupPort {

    Optional<SlaPolicySnapshot> findById(UUID slaPolicyId);

    /** First policy with the given priority (pilot default routing rule). */
    Optional<SlaPolicySnapshot> findByPriority(String priority);
}
