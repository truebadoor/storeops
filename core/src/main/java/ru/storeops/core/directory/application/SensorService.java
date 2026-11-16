package ru.storeops.core.directory.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.dto.SensorUpsert;
import ru.storeops.core.directory.application.dto.SensorView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.Equipment;
import ru.storeops.core.directory.domain.EquipmentRepository;
import ru.storeops.core.directory.domain.EquipmentStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.Sensor;
import ru.storeops.core.directory.domain.SensorCriteria;
import ru.storeops.core.directory.domain.SensorRepository;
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
 * Use cases датчиков. Запись — ADMIN или NETWORK_MANAGER сети магазина (иначе 403).
 * Чтение списка скоупится по claim network_id (#151, по образцу StoreService #148):
 * пользователь с сетевым скоупом (NETWORK_MANAGER) видит только датчики магазинов своей
 * сети; пересечение скоупа и фильтра storeId (чужой магазин) → пустая страница (#80).
 * store_id датчика обязан совпадать с магазином оборудования (409 при расхождении).
 */
@Service
public class SensorService {

    private final SensorRepository sensors;
    private final EquipmentRepository equipment;
    private final StoreRepository stores;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public SensorService(SensorRepository sensors, EquipmentRepository equipment, StoreRepository stores,
                         CurrentUserPort currentUser, ClockPort clock) {
        this.sensors = sensors;
        this.equipment = equipment;
        this.stores = stores;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public SensorView create(SensorUpsert request) {
        Equipment item = loadEquipment(request.equipmentId());
        requireStoreConsistent(item, request.storeId());
        requireEquipmentUsable(item);
        assertNetworkScope(storeNetworkId(item.storeId()));
        if (sensors.existsByEquipmentAndCode(request.equipmentId(), request.code(), null)) {
            throw duplicate(request.code());
        }
        Sensor sensor = Sensor.create(UUID.randomUUID(), request.equipmentId(), request.storeId(),
                request.code(), request.kind(), request.unit(), request.minValue(), request.maxValue(),
                clock.now());
        return toView(sensors.save(sensor));
    }

    @Transactional
    public SensorView update(UUID id, SensorUpsert request) {
        Sensor sensor = load(id);
        assertNetworkScope(storeNetworkId(sensor.storeId()));
        Equipment item = loadEquipment(request.equipmentId());
        requireStoreConsistent(item, request.storeId());
        requireEquipmentUsable(item);
        if (sensors.existsByEquipmentAndCode(request.equipmentId(), request.code(), id)) {
            throw duplicate(request.code());
        }
        sensor.update(request.equipmentId(), request.storeId(), request.code(), request.kind(),
                request.unit(), request.minValue(), request.maxValue(), clock.now());
        return toView(sensors.save(sensor));
    }

    @Transactional(readOnly = true)
    public SensorView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<SensorView> list(UUID storeId, UUID equipmentId, PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        // Read-scope по claim network_id (#151, по образцу StoreService #148): менеджер сети
        // видит только датчики магазинов своей сети; пересечение скоупа и фильтра storeId
        // (чужой магазин) → пустая страница через скоуп-подзапрос, не подмена (#80).
        PageSlice<Sensor> slice =
                sensors.search(new SensorCriteria(storeId, equipmentId, user.networkId()), pageRequest);
        return PageResponses.from(slice, pageRequest, SensorService::toView);
    }

    /**
     * Архивация датчика; идемпотентна. Ссылочных ограничений нет (история и ссылки
     * не ломаются) — в отличие от зоны и SLA-политики. Право записи — как у
     * create/update: ADMIN или NETWORK_MANAGER сети магазина.
     */
    @Transactional
    public SensorView archive(UUID id) {
        Sensor sensor = load(id);
        assertNetworkScope(storeNetworkId(sensor.storeId()));
        if (sensor.status() == EntityStatus.ACTIVE) {
            sensor.archive(clock.now());
            sensors.save(sensor);
        }
        return toView(sensor);
    }

    private void requireEquipmentUsable(Equipment item) {
        if (item.status() == EquipmentStatus.ARCHIVED) {
            throw new DomainRuleViolationException("Оборудование архивировано — датчики недоступны");
        }
    }

    private void requireStoreConsistent(Equipment item, UUID storeId) {
        if (!item.storeId().equals(storeId)) {
            throw new DomainRuleViolationException(
                    "Магазин датчика должен совпадать с магазином оборудования (%s)".formatted(item.storeId()));
        }
    }

    private UUID storeNetworkId(UUID storeId) {
        Store store = stores.findById(storeId).orElseThrow(() -> NotFoundException.of("Магазин", storeId));
        return store.networkId();
    }

    private void assertNetworkScope(UUID networkId) {
        CurrentUser user = currentUser.requireRole(Role.ADMIN, Role.NETWORK_MANAGER);
        if (user.hasRole(Role.NETWORK_MANAGER) && !user.hasRole(Role.ADMIN)) {
            if (user.networkId() == null || !user.networkId().equals(networkId)) {
                throw new AccessDeniedException("Менеджер сети управляет только датчиками своей сети");
            }
        }
    }

    private static DomainRuleViolationException duplicate(String code) {
        return new DomainRuleViolationException(
                "Датчик с кодом '%s' уже существует на этом оборудовании".formatted(code));
    }

    private Equipment loadEquipment(UUID equipmentId) {
        return equipment.findById(equipmentId).orElseThrow(() -> NotFoundException.of("Оборудование", equipmentId));
    }

    private Sensor load(UUID id) {
        return sensors.findById(id).orElseThrow(() -> NotFoundException.of("Датчик", id));
    }

    static SensorView toView(Sensor sensor) {
        return new SensorView(sensor.id(), sensor.equipmentId(), sensor.storeId(), sensor.code(),
                sensor.kind(), sensor.unit(), sensor.minValue(), sensor.maxValue(), sensor.status().name());
    }
}
