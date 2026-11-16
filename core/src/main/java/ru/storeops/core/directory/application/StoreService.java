package ru.storeops.core.directory.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.dto.StoreUpsert;
import ru.storeops.core.directory.application.dto.StoreView;
import ru.storeops.core.directory.domain.EquipmentRepository;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.NetworkRepository;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.ServiceZoneRepository;
import ru.storeops.core.directory.domain.Store;
import ru.storeops.core.directory.domain.StoreCriteria;
import ru.storeops.core.directory.domain.StoreRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases магазинов. Запись — ADMIN или NETWORK_MANAGER своей сети (чужая сеть → 403).
 * Чтение списка скоупится по claim network_id (#148, по образцу NetworkService #86):
 * пользователь с сетевым скоупом (NETWORK_MANAGER) видит только свою сеть; пересечение
 * скоупа и фильтра networkId (чужая сеть) → пустая страница, не подмена (#80).
 * Решение по неоднозначности архивации: магазин архивируется каскадно вместе со своим
 * действующим оборудованием (ACTIVE/UNDER_REPAIR → ARCHIVED), 409 не выбрасывается —
 * поведение задокументировано тестами StoreService/EquipmentService.
 * Повторная архивация идемпотентна.
 */
@Service
public class StoreService {

    private final StoreRepository stores;
    private final NetworkRepository networks;
    private final ServiceZoneRepository zones;
    private final EquipmentRepository equipment;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public StoreService(StoreRepository stores, NetworkRepository networks, ServiceZoneRepository zones,
                        EquipmentRepository equipment, CurrentUserPort currentUser, ClockPort clock) {
        this.stores = stores;
        this.networks = networks;
        this.zones = zones;
        this.equipment = equipment;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public StoreView create(StoreUpsert request) {
        assertNetworkScope(request.networkId());
        requireNetworkExists(request.networkId());
        requireZoneExists(request.serviceZoneId());
        if (stores.existsByNetworkAndCode(request.networkId(), request.code(), null)) {
            throw duplicate(request.code());
        }
        Store store = Store.create(UUID.randomUUID(), request.networkId(), request.serviceZoneId(),
                request.code(), request.name(), request.address(), request.latitude(), request.longitude(),
                request.timezone(), clock.now());
        return toView(stores.save(store));
    }

    @Transactional
    public StoreView update(UUID id, StoreUpsert request) {
        Store store = load(id);
        // скоуп проверяется и по старой, и по новой сети: менеджер не может «перевесить» магазин
        assertNetworkScope(store.networkId());
        assertNetworkScope(request.networkId());
        requireNetworkExists(request.networkId());
        requireZoneExists(request.serviceZoneId());
        if (stores.existsByNetworkAndCode(request.networkId(), request.code(), id)) {
            throw duplicate(request.code());
        }
        store.update(request.networkId(), request.serviceZoneId(), request.code(), request.name(),
                request.address(), request.latitude(), request.longitude(), request.timezone(), clock.now());
        return toView(stores.save(store));
    }

    @Transactional(readOnly = true)
    public StoreView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<StoreView> list(UUID networkId, UUID zoneId, EntityStatus status, String q,
                                        PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        // Read-scope по claim network_id (#148, по образцу NetworkService #86): пользователь
        // с сетевым скоупом (NETWORK_MANAGER) видит только свою сеть. Пересечение скоупа и
        // фильтра networkId (чужая сеть) → честная пустая страница, не подмена данными своей
        // сети (прецедент #80). Прочие роли (без network_id) — без ограничений.
        UUID effectiveNetworkId = networkId;
        if (user.networkId() != null) {
            if (networkId != null && !networkId.equals(user.networkId())) {
                return emptyPage(pageRequest);
            }
            effectiveNetworkId = user.networkId();
        }
        PageSlice<Store> slice =
                stores.search(new StoreCriteria(effectiveNetworkId, zoneId, status, q), pageRequest);
        return PageResponses.from(slice, pageRequest, StoreService::toView);
    }

    /** Пустая страница с текущими page/size — пересечение скоупа и фильтра пусто (#80). */
    private static PageResponse<StoreView> emptyPage(PageRequest pageRequest) {
        return PageResponses.from(new PageSlice<>(List.of(), 0), pageRequest, StoreService::toView);
    }

    @Transactional
    public StoreView archive(UUID id) {
        Store store = load(id);
        assertNetworkScope(store.networkId());
        if (store.status() == EntityStatus.ACTIVE) {
            store.archive(clock.now());
            stores.save(store);
            // каскадная архивация оборудования магазина (см. javadoc класса)
            equipment.archiveAllByStore(id, clock.now())
                    .forEach(equipment::save);
        }
        return toView(store);
    }

    private void assertNetworkScope(UUID networkId) {
        CurrentUser user = currentUser.requireRole(Role.ADMIN, Role.NETWORK_MANAGER);
        if (user.hasRole(Role.NETWORK_MANAGER) && !user.hasRole(Role.ADMIN)) {
            if (user.networkId() == null || !user.networkId().equals(networkId)) {
                throw new AccessDeniedException("Менеджер сети управляет только магазинами своей сети");
            }
        }
    }

    private void requireNetworkExists(UUID networkId) {
        networks.findById(networkId).orElseThrow(() -> NotFoundException.of("Сеть", networkId));
    }

    private void requireZoneExists(UUID zoneId) {
        if (zoneId != null) {
            zones.findById(zoneId).orElseThrow(() -> NotFoundException.of("Сервисная зона", zoneId));
        }
    }

    private static DomainRuleViolationException duplicate(String code) {
        return new DomainRuleViolationException("Магазин с кодом '%s' уже существует в этой сети".formatted(code));
    }

    private Store load(UUID id) {
        return stores.findById(id).orElseThrow(() -> NotFoundException.of("Магазин", id));
    }

    static StoreView toView(Store store) {
        return new StoreView(store.id(), store.networkId(), store.serviceZoneId(), store.code(),
                store.name(), store.address(), store.latitude(), store.longitude(),
                store.timezone(), store.status().name());
    }
}
