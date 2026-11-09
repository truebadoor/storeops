package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

interface ActJpaRepository extends JpaRepository<ActEntity, UUID>, JpaSpecificationExecutor<ActEntity> {

    /** Next value of act_number_seq (number ACT-YYYY-NNNNNN). */
    @Query(value = "SELECT nextval('act_number_seq')", nativeQuery = true)
    Long nextNumberValue();
}
