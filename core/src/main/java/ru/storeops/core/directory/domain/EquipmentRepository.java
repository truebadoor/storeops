package ru.storeops.core.directory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория оборудования. */
public interface EquipmentRepository {

    Equipment save(Equipment equipment);

    Optional<Equipment> findById(UUID id);

    boolean existsByStoreAndCode(UUID storeId, String code, UUID excludeId);

    boolean existsByQrCode(String qrCode, UUID excludeId);

    PageSlice<Equipment> search(EquipmentCriteria criteria, PageRequest pageRequest);

    /** Количество неархивированного оборудования магазина (правило архивации магазина). */
    long countActiveByStore(UUID storeId);

    /** Каскадная архивация: ACTIVE и UNDER_REPAIR оборудование магазина → ARCHIVED. */
    List<Equipment> archiveAllByStore(UUID storeId, java.time.Instant now);
}
