package ru.storeops.core.contracting.application.port;

import java.util.Optional;
import java.util.UUID;

/** Port to the contracting context: contractor name lookup by id. */
public interface ContractorLookupPort {

    Optional<String> findNameById(UUID contractorId);
}
