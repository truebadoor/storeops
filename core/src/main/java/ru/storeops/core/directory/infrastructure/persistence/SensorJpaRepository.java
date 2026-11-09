package ru.storeops.core.directory.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SensorJpaRepository
        extends JpaRepository<SensorEntity, UUID>, JpaSpecificationExecutor<SensorEntity> {

    boolean existsByEquipmentIdAndCode(UUID equipmentId, String code);
}
