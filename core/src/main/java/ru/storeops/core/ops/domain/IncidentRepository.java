package ru.storeops.core.ops.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт репозитория инцидентов; адаптер — infrastructure.persistence. */
public interface IncidentRepository {

    Optional<Incident> findById(UUID id);

    Incident save(Incident incident);

    Page<Incident> search(IncidentFilter filter, Pageable pageable);
}
