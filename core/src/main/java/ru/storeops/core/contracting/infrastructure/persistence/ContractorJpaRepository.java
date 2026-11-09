package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ContractorJpaRepository
        extends JpaRepository<ContractorEntity, UUID>, JpaSpecificationExecutor<ContractorEntity> {
}
