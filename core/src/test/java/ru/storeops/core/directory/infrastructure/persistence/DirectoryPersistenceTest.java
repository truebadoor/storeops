package ru.storeops.core.directory.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.directory.domain.Equipment;
import ru.storeops.core.directory.domain.EquipmentKind;
import ru.storeops.core.directory.domain.EquipmentRepository;
import ru.storeops.core.directory.domain.EquipmentStatus;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.Network;
import ru.storeops.core.directory.domain.NetworkCriteria;
import ru.storeops.core.directory.domain.NetworkRepository;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.Sensor;
import ru.storeops.core.directory.domain.SensorRepository;
import ru.storeops.core.directory.domain.ServiceZone;
import ru.storeops.core.directory.domain.ServiceZoneRepository;
import ru.storeops.core.directory.domain.Store;
import ru.storeops.core.directory.domain.StoreCriteria;
import ru.storeops.core.directory.domain.StoreRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Репозитории directory: roundtrip, уникальности, фильтры, каскадная архивация
 * оборудования, StoreLookupPort (found/not-found).
 */
class DirectoryPersistenceTest extends AbstractIntegrationTest {

    @Autowired NetworkRepository networks;
    @Autowired ServiceZoneRepository zones;
    @Autowired StoreRepository stores;
    @Autowired EquipmentRepository equipment;
    @Autowired SensorRepository sensors;
    @Autowired StoreLookupPort storeLookup;
    @Autowired ru.storeops.core.ops.application.port.NetworkStoresLookupPort networkStoresLookup;
    @Autowired ClockPort clock;

    private static String uniq(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private Network newNetwork(String code) {
        return networks.save(Network.create(UUID.randomUUID(), code, "Сеть " + code, clock.now()));
    }

    private Store newStore(Network network, String code) {
        return stores.save(Store.create(UUID.randomUUID(), network.id(), null, code, "Магазин " + code,
                "ул. Тестовая, 10", null, null, "Europe/Moscow", clock.now()));
    }

    private Equipment newEquipment(Store store, String code, String qr, EquipmentStatus status) {
        Equipment item = Equipment.create(UUID.randomUUID(), store.id(), code, "Оборудование " + code,
                EquipmentKind.REFRIGERATION, null, null, qr, null, null, clock.now());
        if (status == EquipmentStatus.UNDER_REPAIR) {
            item = Equipment.rehydrate(item.id(), item.storeId(), item.code(), item.name(), item.kind(),
                    item.model(), item.serialNumber(), item.qrCode(), item.installedAt(), item.warrantyUntil(),
                    EquipmentStatus.UNDER_REPAIR, item.createdAt(), item.updatedAt());
        }
        return equipment.save(item);
    }

    @Test
    void save_networkRoundTrip() {
        String code = uniq("net");
        Network saved = newNetwork(code);

        var loaded = networks.findById(saved.id());

        assertThat(loaded).isPresent();
        assertThat(loaded.get().code()).isEqualTo(code);
        assertThat(loaded.get().status()).isEqualTo(EntityStatus.ACTIVE);
    }

    @Test
    void existsByCode_detectsDuplicatesAndExcludesSelf() {
        String code = uniq("net");
        Network saved = newNetwork(code);

        assertThat(networks.existsByCode(code, null)).isTrue();
        assertThat(networks.existsByCode(code, saved.id())).isFalse();
        assertThat(networks.existsByCode(uniq("other"), null)).isFalse();
    }

    @Test
    void search_networkQFiltersByCodeAndName() {
        String codeMarker = uniq("qnet");
        String nameMarker = uniq("qname");
        Network byCode = newNetwork(codeMarker);
        Network byName = networks.save(Network.create(UUID.randomUUID(), uniq("net"),
                "Сеть " + nameMarker, clock.now()));

        // q по коду без учёта регистра
        PageSlice<Network> byCodeQ = networks.search(
                new NetworkCriteria(null, null, codeMarker.toUpperCase()), PageRequest.of(0, 50));
        assertThat(byCodeQ.content()).extracting(Network::id).containsExactly(byCode.id());

        // q по части имени
        PageSlice<Network> byNameQ = networks.search(
                new NetworkCriteria(null, null, nameMarker), PageRequest.of(0, 50));
        assertThat(byNameQ.content()).extracting(Network::id).containsExactly(byName.id());

        // скоуп пользователя + q
        PageSlice<Network> scoped = networks.search(
                new NetworkCriteria(EntityStatus.ACTIVE, byName.id(), nameMarker), PageRequest.of(0, 50));
        assertThat(scoped.content()).extracting(Network::id).containsExactly(byName.id());

        // q без совпадений → пустая страница
        PageSlice<Network> empty = networks.search(
                new NetworkCriteria(null, null, "нет-такой-XXX"), PageRequest.of(0, 50));
        assertThat(empty.content()).isEmpty();
        assertThat(empty.total()).isZero();
    }

    @Test
    void save_storeRoundTripWithZone() {
        Network network = newNetwork(uniq("net"));
        ServiceZone zone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        String code = uniq("st");

        Store saved = stores.save(Store.create(UUID.randomUUID(), network.id(), zone.id(), code,
                "Магазин", "адрес", new BigDecimal("55.751244"), new BigDecimal("37.618423"),
                "Europe/Moscow", clock.now()));

        var loaded = stores.findById(saved.id());
        assertThat(loaded).isPresent();
        assertThat(loaded.get().serviceZoneId()).isEqualTo(zone.id());
        assertThat(loaded.get().latitude()).isEqualByComparingTo(new BigDecimal("55.751244"));
    }

    @Test
    void existsByNetworkAndCode_storeDuplicateDetection() {
        Network network = newNetwork(uniq("net"));
        Store store = newStore(network, uniq("st"));

        assertThat(stores.existsByNetworkAndCode(network.id(), store.code(), null)).isTrue();
        assertThat(stores.existsByNetworkAndCode(network.id(), store.code(), store.id())).isFalse();
        // тот же код в другой сети — не дубликат
        Network other = newNetwork(uniq("net"));
        assertThat(stores.existsByNetworkAndCode(other.id(), store.code(), null)).isFalse();
    }

    @Test
    void search_storeFiltersAndPagination() {
        Network network = newNetwork(uniq("net"));
        Network otherNetwork = newNetwork(uniq("net"));
        ServiceZone zone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));

        Store s1 = stores.save(Store.create(UUID.randomUUID(), network.id(), zone.id(), "AAA-1",
                "Пятёрочка Центр", "ул. Ленина, 1", null, null, "Europe/Moscow", clock.now()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(2));
        Store s2 = stores.save(Store.create(UUID.randomUUID(), network.id(), null, "BBB-2",
                "Магнит Северный", "ул. Гагарина, 2", null, null, "Europe/Moscow", clock.now()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(2));
        Store s3 = stores.save(Store.create(UUID.randomUUID(), otherNetwork.id(), null, "AAA-3",
                "Другая сеть", null, null, null, "Europe/Moscow", clock.now()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(2));
        stores.save(Store.rehydrate(UUID.randomUUID(), network.id(), null, "AAA-9", "Архивный", null,
                null, null, "Europe/Moscow", EntityStatus.ARCHIVED, clock.now(), clock.now()));

        // фильтр по сети
        PageSlice<Store> byNetwork = stores.search(new StoreCriteria(network.id(), null, null, null),
                PageRequest.of(0, 10));
        assertThat(byNetwork.total()).isEqualTo(3); // AAA-1, BBB-2, AAA-9

        // фильтр по зоне
        PageSlice<Store> byZone = stores.search(new StoreCriteria(null, zone.id(), null, null),
                PageRequest.of(0, 10));
        assertThat(byZone.content()).extracting(Store::id).containsExactly(s1.id());

        // фильтр по статусу
        PageSlice<Store> active = stores.search(new StoreCriteria(network.id(), null, EntityStatus.ACTIVE, null),
                PageRequest.of(0, 10));
        assertThat(active.total()).isEqualTo(2);

        // поиск q по code/name/address (скоуп по своей сети: общая БД содержит данные других тест-классов)
        PageSlice<Store> byQ = stores.search(new StoreCriteria(network.id(), null, null, "пятёрочка"),
                PageRequest.of(0, 10));
        assertThat(byQ.content()).extracting(Store::id).containsExactly(s1.id());
        PageSlice<Store> byQCode = stores.search(new StoreCriteria(network.id(), null, null, "bbb-"),
                PageRequest.of(0, 10));
        assertThat(byQCode.content()).extracting(Store::id).containsExactly(s2.id());

        // пагинация: page=0, size=2
        PageSlice<Store> page1 = stores.search(new StoreCriteria(network.id(), null, null, null),
                PageRequest.of(0, 2));
        assertThat(page1.content()).hasSize(2);
        assertThat(page1.total()).isEqualTo(3);

        // пустая страница за пределами результата
        PageSlice<Store> empty = stores.search(new StoreCriteria(network.id(), null, null, "нет-такого-XXX"),
                PageRequest.of(0, 10));
        assertThat(empty.content()).isEmpty();
        assertThat(empty.total()).isZero();
    }

    @Test
    void countActiveByNetwork_countsOnlyActive() {
        Network network = newNetwork(uniq("net"));
        Store active = newStore(network, uniq("st"));
        stores.save(Store.rehydrate(UUID.randomUUID(), network.id(), null, uniq("st"), "Архив", null,
                null, null, "Europe/Moscow", EntityStatus.ARCHIVED, clock.now(), clock.now()));

        assertThat(stores.countActiveByNetwork(network.id())).isEqualTo(1);
    }

    @Test
    void archiveAllByStore_cascadesActiveAndUnderRepairButNotDecommissioned() {
        Network network = newNetwork(uniq("net"));
        Store store = newStore(network, uniq("st"));

        Equipment eqActive = newEquipment(store, uniq("eq"), null, EquipmentStatus.ACTIVE);
        Equipment eqRepair = newEquipment(store, uniq("eq"), null, EquipmentStatus.UNDER_REPAIR);
        Equipment eqDecommissioned = Equipment.rehydrate(UUID.randomUUID(), store.id(), uniq("eq"),
                "Списанное", EquipmentKind.REFRIGERATION, null, null, null, null, null,
                EquipmentStatus.DECOMMISSIONED, clock.now(), clock.now());
        equipment.save(eqDecommissioned);

        List<Equipment> archived = equipment.archiveAllByStore(store.id(), clock.now());

        assertThat(archived).extracting(Equipment::id)
                .containsExactlyInAnyOrder(eqActive.id(), eqRepair.id());
        assertThat(equipment.findById(eqActive.id()).orElseThrow().status()).isEqualTo(EquipmentStatus.ARCHIVED);
        assertThat(equipment.findById(eqRepair.id()).orElseThrow().status()).isEqualTo(EquipmentStatus.ARCHIVED);
        assertThat(equipment.findById(eqDecommissioned.id()).orElseThrow().status())
                .isEqualTo(EquipmentStatus.DECOMMISSIONED);
    }

    @Test
    void existsByQrCode_detectsQrDuplicates() {
        Network network = newNetwork(uniq("net"));
        Store store = newStore(network, uniq("st"));
        Equipment item = newEquipment(store, uniq("eq"), "QR-" + UUID.randomUUID().toString().substring(0, 8),
                EquipmentStatus.ACTIVE);

        assertThat(equipment.existsByQrCode(item.qrCode(), null)).isTrue();
        assertThat(equipment.existsByQrCode(item.qrCode(), item.id())).isFalse();
    }

    @Test
    void sensors_duplicateCodePerEquipment() {
        Network network = newNetwork(uniq("net"));
        Store store = newStore(network, uniq("st"));
        Equipment item = newEquipment(store, uniq("eq"), null, EquipmentStatus.ACTIVE);

        Sensor sensor = sensors.save(Sensor.create(UUID.randomUUID(), item.id(), store.id(), "T-1",
                "TEMPERATURE", "°C", null, null, clock.now()));

        assertThat(sensors.existsByEquipmentAndCode(item.id(), "T-1", null)).isTrue();
        assertThat(sensors.existsByEquipmentAndCode(item.id(), "T-1", sensor.id())).isFalse();

        var byEquipment = sensors.search(
                new ru.storeops.core.directory.domain.SensorCriteria(store.id(), item.id(), null),
                PageRequest.of(0, 10));
        assertThat(byEquipment.content()).extracting(Sensor::id).containsExactly(sensor.id());
    }

    @Test
    void storeLookupPort_foundReturnsSnapshot() {
        Network network = newNetwork(uniq("net"));
        Store store = newStore(network, uniq("st"));

        var snapshot = storeLookup.findById(store.id());

        assertThat(snapshot).isPresent();
        StoreSnapshot s = snapshot.get();
        assertThat(s.id()).isEqualTo(store.id());
        assertThat(s.networkId()).isEqualTo(network.id());
        assertThat(s.code()).isEqualTo(store.code());
        assertThat(s.timezone()).isEqualTo("Europe/Moscow");
        assertThat(s.status()).isEqualTo("ACTIVE");
    }

    @Test
    void storeLookupPort_notFoundReturnsEmpty() {
        assertThat(storeLookup.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void networkStoresLookupPort_returnsOnlyActiveStoresOfNetwork() {
        Network network = newNetwork(uniq("net"));
        Network otherNetwork = newNetwork(uniq("net"));

        Store active1 = newStore(network, uniq("st"));
        Store active2 = newStore(network, uniq("st"));
        stores.save(Store.rehydrate(UUID.randomUUID(), network.id(), null, uniq("st"), "Архивный", null,
                null, null, "Europe/Moscow", EntityStatus.ARCHIVED, clock.now(), clock.now()));
        newStore(otherNetwork, uniq("st"));

        var ids = networkStoresLookup.findActiveStoreIds(network.id());

        assertThat(ids).containsExactlyInAnyOrder(active1.id(), active2.id());
        assertThat(networkStoresLookup.findActiveStoreIds(UUID.randomUUID())).isEmpty();
        assertThat(networkStoresLookup.findActiveStoreIds(null)).isEmpty();
    }

    @Test
    void search_zonesByStatusAndPaging() {
        zones.save(ServiceZone.create(UUID.randomUUID(), uniq("Зона"), null, clock.now()));

        var page = zones.search(EntityStatus.ACTIVE, PageRequest.of(0, 1));
        assertThat(page.content()).hasSize(1);
        assertThat(page.total()).isGreaterThanOrEqualTo(1);

        var emptyPage = zones.search(EntityStatus.ACTIVE, PageRequest.of(500, 100));
        assertThat(emptyPage.content()).isEmpty();
    }
}
