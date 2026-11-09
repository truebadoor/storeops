package ru.storeops.core.directory.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория датчиков. */
public interface SensorRepository {

    Sensor save(Sensor sensor);

    Optional<Sensor> findById(UUID id);

    boolean existsByEquipmentAndCode(UUID equipmentId, String code, UUID excludeId);

    PageSlice<Sensor> search(SensorCriteria criteria, PageRequest pageRequest);
}
