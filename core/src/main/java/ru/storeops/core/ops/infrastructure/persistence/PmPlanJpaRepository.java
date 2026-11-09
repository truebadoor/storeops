package ru.storeops.core.ops.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PmPlanJpaRepository extends JpaRepository<PmPlanEntity, UUID>, JpaSpecificationExecutor<PmPlanEntity> {

    @Query("SELECT p FROM PmPlanEntity p WHERE p.isActive = true AND p.nextDueAt IS NOT NULL AND p.nextDueAt <= :now")
    List<PmPlanEntity> findDue(@Param("now") Instant now);
}
