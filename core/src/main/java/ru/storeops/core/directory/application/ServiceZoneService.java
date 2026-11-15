package ru.storeops.core.directory.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.dto.ServiceZoneUpsert;
import ru.storeops.core.directory.application.dto.ServiceZoneView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.ServiceZone;
import ru.storeops.core.directory.domain.ServiceZoneRepository;
import ru.storeops.core.directory.domain.StoreRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/** Use cases сервисных зон. Запись — ADMIN; чтение — любой аутентифицированный. */
@Service
public class ServiceZoneService {

    private final ServiceZoneRepository zones;
    private final StoreRepository stores;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public ServiceZoneService(ServiceZoneRepository zones, StoreRepository stores,
                              CurrentUserPort currentUser, ClockPort clock) {
        this.zones = zones;
        this.stores = stores;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public ServiceZoneView create(ServiceZoneUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        ServiceZone zone = ServiceZone.create(UUID.randomUUID(), request.name(), request.description(), clock.now());
        return toView(zones.save(zone));
    }

    @Transactional
    public ServiceZoneView update(UUID id, ServiceZoneUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        ServiceZone zone = load(id);
        zone.update(request.name(), request.description(), clock.now());
        return toView(zones.save(zone));
    }

    @Transactional(readOnly = true)
    public ServiceZoneView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceZoneView> list(EntityStatus status, PageRequest pageRequest) {
        currentUser.require();
        PageSlice<ServiceZone> slice = zones.search(status, pageRequest);
        return PageResponses.from(slice, pageRequest, ServiceZoneService::toView);
    }

    /**
     * Архивация зоны (ADMIN); идемпотентна. 409, если в зоне есть активные магазины —
     * то же правило, что у архивации сети: зона не должна «повисать» занятой.
     */
    @Transactional
    public ServiceZoneView archive(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        ServiceZone zone = load(id);
        if (zone.status() == EntityStatus.ACTIVE) {
            long activeStores = stores.countActiveByServiceZone(id);
            if (activeStores > 0) {
                throw new DomainRuleViolationException(
                        "Сервисная зона содержит %d активных магазинов — архивация невозможна"
                                .formatted(activeStores));
            }
            zone.archive(clock.now());
            zones.save(zone);
        }
        return toView(zone);
    }

    private ServiceZone load(UUID id) {
        return zones.findById(id).orElseThrow(() -> NotFoundException.of("Сервисная зона", id));
    }

    static ServiceZoneView toView(ServiceZone zone) {
        return new ServiceZoneView(zone.id(), zone.name(), zone.description(), zone.status().name());
    }
}
