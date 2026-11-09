package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SlaPolicyJpaRepository
        extends JpaRepository<SlaPolicyEntity, UUID>, JpaSpecificationExecutor<SlaPolicyEntity> {

    /**
     * Первая политика заданного приоритета — детерминированный порядок (created_at, id);
     * правило маршрутизации пилота для ops (SlaPolicyLookupPort.findByPriority).
     */
    Optional<SlaPolicyEntity> findFirstByPriorityOrderByCreatedAtAscIdAsc(String priority);
}
