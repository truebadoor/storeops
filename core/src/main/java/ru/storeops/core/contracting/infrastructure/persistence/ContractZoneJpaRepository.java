package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractZoneJpaRepository extends JpaRepository<ContractZoneEntity, ContractZoneEntity.Pk> {

    List<ContractZoneEntity> findByContractId(UUID contractId);

    /**
     * Массовое удаление зон договора. clearAutomatically обязателен: без него managed-копии
     * строк зон (загруженные findById в той же транзакции) подавляют повторные INSERT тех же
     * PK после bulk-delete (merge вместо persist) — зоны «исчезали» при activate/terminate.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from ContractZoneEntity cz where cz.contractId = :contractId")
    void deleteByContractId(@Param("contractId") UUID contractId);
}
