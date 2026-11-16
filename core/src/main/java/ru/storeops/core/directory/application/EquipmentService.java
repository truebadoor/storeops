package ru.storeops.core.directory.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.dto.EquipmentUpsert;
import ru.storeops.core.directory.application.dto.EquipmentView;
import ru.storeops.core.directory.domain.Equipment;
import ru.storeops.core.directory.domain.EquipmentCriteria;
import ru.storeops.core.directory.domain.EquipmentKind;
import ru.storeops.core.directory.domain.EquipmentRepository;
import ru.storeops.core.directory.domain.EquipmentStatus;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.Store;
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
 * Use cases оборудования. Запись — ADMIN или NETWORK_MANAGER сети магазина (иначе 403).
 * Чтение списка скоупится по claim network_id (#151, по образцу StoreService #148):
 * пользователь с сетевым скоупом (NETWORK_MANAGER) видит только оборудование магазинов
 * своей сети; пересечение скоупа и фильтра storeId (чужой магазин) → пустая страница (#80).
 * Создание/изменение в архивированном магазине запрещено (409).
 * Правило архивации: идемпотентно, без 409 (каскад решается на уровне магазина — см. StoreService).
 */
@Service
public class EquipmentService {

    private final EquipmentRepository equipment;
    private final StoreRepository stores;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public EquipmentService(EquipmentRepository equipment, StoreRepository stores,
                            CurrentUserPort currentUser, ClockPort clock) {
        this.equipment = equipment;
        this.stores = stores;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public EquipmentView create(EquipmentUpsert request) {
        Store store = loadStore(request.storeId());
        assertNetworkScope(store.networkId());
        requireStoreNotArchived(store);
        requireCodeFree(request.storeId(), request.code(), null);
        requireQrFree(request.qrCode(), null);
        Equipment item = Equipment.create(UUID.randomUUID(), request.storeId(), request.code(),
                request.name(), request.kind(), request.model(), request.serialNumber(), request.qrCode(),
                request.installedAt(), request.warrantyUntil(), clock.now());
        return toView(equipment.save(item));
    }

    @Transactional
    public EquipmentView update(UUID id, EquipmentUpsert request) {
        Equipment item = load(id);
        Store currentStore = loadStore(item.storeId());
        assertNetworkScope(currentStore.networkId());
        Store newStore = loadStore(request.storeId());
        assertNetworkScope(newStore.networkId());
        requireStoreNotArchived(newStore);
        requireCodeFree(request.storeId(), request.code(), id);
        requireQrFree(request.qrCode(), id);
        item.update(request.storeId(), request.code(), request.name(), request.kind(),
                request.model(), request.serialNumber(), request.qrCode(),
                request.installedAt(), request.warrantyUntil(), clock.now());
        return toView(equipment.save(item));
    }

    @Transactional(readOnly = true)
    public EquipmentView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<EquipmentView> list(UUID storeId, EquipmentKind kind, EquipmentStatus status,
                                            String q, PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        // Read-scope по claim network_id (#151, по образцу StoreService #148): менеджер сети
        // видит только оборудование магазинов своей сети. Пересечение скоупа и фильтра storeId
        // (чужой магазин) → пустая страница через скоуп-подзапрос, не подмена (#80).
        PageSlice<Equipment> slice = equipment.search(
                new EquipmentCriteria(storeId, kind, status, q, user.networkId()), pageRequest);
        return PageResponses.from(slice, pageRequest, EquipmentService::toView);
    }

    /** Архивация оборудования; идемпотентна. */
    @Transactional
    public EquipmentView archive(UUID id) {
        Equipment item = load(id);
        Store store = loadStore(item.storeId());
        assertNetworkScope(store.networkId());
        item.archive(clock.now());
        return toView(equipment.save(item));
    }

    private void assertNetworkScope(UUID networkId) {
        CurrentUser user = currentUser.requireRole(Role.ADMIN, Role.NETWORK_MANAGER);
        if (user.hasRole(Role.NETWORK_MANAGER) && !user.hasRole(Role.ADMIN)) {
            if (user.networkId() == null || !user.networkId().equals(networkId)) {
                throw new AccessDeniedException("Менеджер сети управляет только оборудованием своей сети");
            }
        }
    }

    private void requireStoreNotArchived(Store store) {
        if (store.status() == EntityStatus.ARCHIVED) {
            throw new DomainRuleViolationException("Магазин архивирован — изменение оборудования невозможно");
        }
    }

    private void requireCodeFree(UUID storeId, String code, UUID excludeId) {
        if (equipment.existsByStoreAndCode(storeId, code, excludeId)) {
            throw new DomainRuleViolationException(
                    "Оборудование с кодом '%s' уже существует в этом магазине".formatted(code));
        }
    }

    private void requireQrFree(String qrCode, UUID excludeId) {
        if (qrCode != null && equipment.existsByQrCode(qrCode, excludeId)) {
            throw new DomainRuleViolationException("QR-код '%s' уже привязан к другому оборудованию".formatted(qrCode));
        }
    }

    private Store loadStore(UUID storeId) {
        return stores.findById(storeId).orElseThrow(() -> NotFoundException.of("Магазин", storeId));
    }

    private Equipment load(UUID id) {
        return equipment.findById(id).orElseThrow(() -> NotFoundException.of("Оборудование", id));
    }

    static EquipmentView toView(Equipment item) {
        return new EquipmentView(item.id(), item.storeId(), item.code(), item.name(), item.kind(),
                item.model(), item.serialNumber(), item.qrCode(), item.installedAt(), item.warrantyUntil(),
                item.status().name());
    }
}
