package ru.storeops.core.directory.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория сервисных зон. */
public interface ServiceZoneRepository {

    ServiceZone save(ServiceZone zone);

    Optional<ServiceZone> findById(UUID id);

    PageSlice<ServiceZone> search(EntityStatus status, PageRequest pageRequest);
}
