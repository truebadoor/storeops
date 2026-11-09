package ru.storeops.core.directory.application.port;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.directory.application.dto.StoreSnapshot;

/** Port to the directory context: store lookup (geofence check, views). */
public interface StoreLookupPort {

    Optional<StoreSnapshot> findById(UUID storeId);
}
