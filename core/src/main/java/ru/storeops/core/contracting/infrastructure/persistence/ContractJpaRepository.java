package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractJpaRepository
        extends JpaRepository<ContractEntity, UUID>, JpaSpecificationExecutor<ContractEntity> {

    @Query("""
            select count(c) from ContractEntity c
            where c.contractorId = :contractorId and c.status in ('DRAFT', 'ACTIVE')
            """)
    long countNonTerminatedByContractor(@Param("contractorId") UUID contractorId);
}
