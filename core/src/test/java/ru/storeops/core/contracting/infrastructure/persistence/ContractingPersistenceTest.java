package ru.storeops.core.contracting.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;
import ru.storeops.core.contracting.domain.Contractor;
import ru.storeops.core.contracting.domain.ContractorCriteria;
import ru.storeops.core.contracting.domain.ContractorRepository;
import ru.storeops.core.contracting.domain.Contract;
import ru.storeops.core.contracting.domain.ContractRepository;
import ru.storeops.core.contracting.domain.ContractStatus;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.contracting.domain.Priority;
import ru.storeops.core.contracting.domain.SlaPolicy;
import ru.storeops.core.contracting.domain.SlaPolicyRepository;
import ru.storeops.core.directory.domain.Network;
import ru.storeops.core.directory.domain.NetworkRepository;
import ru.storeops.core.directory.domain.ServiceZone;
import ru.storeops.core.directory.domain.ServiceZoneRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Репозитории contracting: roundtrip, зоны договора (замена набора), уникальности,
 * фильтры через активные договоры, SlaPolicyLookupPort (findById/findByPriority).
 */
class ContractingPersistenceTest extends AbstractIntegrationTest {

    @Autowired ContractorRepository contractors;
    @Autowired ContractRepository contracts;
    @Autowired SlaPolicyRepository slaPolicies;
    @Autowired SlaPolicyLookupPort slaPolicyLookup;
    @Autowired NetworkRepository networks;
    @Autowired ServiceZoneRepository zones;
    @Autowired ru.storeops.core.directory.domain.StoreRepository stores;
    @Autowired ru.storeops.core.ops.application.port.ContractZoneLookupPort contractZoneLookup;
    @Autowired ClockPort clock;

    private static String uniq(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private Contractor newContractor(String name) {
        return contractors.save(Contractor.create(UUID.randomUUID(), name, null, null, null, null, clock.now()));
    }

    private Network newNetwork() {
        String code = uniq("net");
        return networks.save(Network.create(UUID.randomUUID(), code, "Сеть " + code, clock.now()));
    }

    private Contract newContract(Contractor contractor, Network network, Set<UUID> zoneIds) {
        Contract contract = Contract.create(UUID.randomUUID(), contractor.id(), network.id(),
                uniq("Д-"), LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"), clock.now());
        contract.replaceZones(zoneIds, clock.now());
        return contracts.save(contract);
    }

    @Test
    void save_contractorRoundTrip() {
        String name = uniq("ООО");
        Contractor saved = contractors.save(
                Contractor.create(UUID.randomUUID(), name, "7701234567", "+7 495 000-00-00", "a@b.ru",
                        "Контакт", clock.now()));

        var loaded = contractors.findById(saved.id());
        assertThat(loaded).isPresent();
        assertThat(loaded.get().name()).isEqualTo(name);
        assertThat(loaded.get().inn()).isEqualTo("7701234567");
        assertThat(loaded.get().status()).isEqualTo(EntityStatus.ACTIVE);
    }

    @Test
    void existsByInn_detectsDuplicatesAndExcludesSelf() {
        // уникальный ИНН на прогон: БД тестов общая, «seed»-данные могут пересекаться
        String inn = "77" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 8);
        Contractor saved = contractors.save(
                Contractor.create(UUID.randomUUID(), "ООО", inn, null, null, null, clock.now()));

        assertThat(contractors.existsByInn(inn, null)).isTrue();
        assertThat(contractors.existsByInn(inn, saved.id())).isFalse();
    }

    @Test
    void save_contractRoundTripWithZones() {
        Contractor contractor = newContractor(uniq("ООО"));
        Network network = newNetwork();
        ServiceZone zone1 = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        ServiceZone zone2 = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));

        Contract saved = newContract(contractor, network, new LinkedHashSet<>(Set.of(zone1.id(), zone2.id())));

        var loaded = contracts.findById(saved.id());
        assertThat(loaded).isPresent();
        assertThat(loaded.get().status()).isEqualTo(ContractStatus.DRAFT);
        assertThat(loaded.get().zoneIds()).containsExactlyInAnyOrder(zone1.id(), zone2.id());
    }

    @Test
    void save_replaceZonesRemovesOldLinks() {
        Contractor contractor = newContractor(uniq("ООО"));
        Network network = newNetwork();
        ServiceZone zone1 = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        ServiceZone zone2 = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));

        Contract contract = newContract(contractor, network, new LinkedHashSet<>(Set.of(zone1.id())));
        contract.replaceZones(Set.of(zone2.id()), clock.now());
        contracts.save(contract);

        var reloaded = contracts.findById(contract.id()).orElseThrow();
        assertThat(reloaded.zoneIds()).containsExactly(zone2.id());
    }

    @Test
    void existsByNetworkAndNumber_detectsDuplicatesAndExcludesSelf() {
        Contractor contractor = newContractor(uniq("ООО"));
        Network network = newNetwork();
        String number = uniq("Д-");
        Contract contract = Contract.create(UUID.randomUUID(), contractor.id(), network.id(), number,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"), clock.now());
        contracts.save(contract);

        assertThat(contracts.existsByNetworkAndNumber(network.id(), number, null)).isTrue();
        assertThat(contracts.existsByNetworkAndNumber(network.id(), number, contract.id())).isFalse();
        // тот же номер в другой сети — не дубликат
        assertThat(contracts.existsByNetworkAndNumber(newNetwork().id(), number, null)).isFalse();
    }

    @Test
    void countNonTerminatedByContractor_countsDraftAndActiveOnly() {
        Contractor contractor = newContractor(uniq("ООО"));
        Network network = newNetwork();

        assertThat(contracts.countNonTerminatedByContractor(contractor.id())).isZero();

        Contract draft = newContract(contractor, network, Set.of());
        assertThat(contracts.countNonTerminatedByContractor(contractor.id())).isEqualTo(1);

        ServiceZone zone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        Contract active = newContract(contractor, network, Set.of(zone.id()));
        active.activate(clock.now());
        contracts.save(active);
        assertThat(contracts.countNonTerminatedByContractor(contractor.id())).isEqualTo(2);

        Contract terminated = newContract(contractor, network, Set.of(zone.id()));
        terminated.terminate(clock.now());
        contracts.save(terminated);
        assertThat(contracts.countNonTerminatedByContractor(contractor.id())).isEqualTo(2);
    }

    @Test
    void search_contractorsThroughActiveContractsByNetworkAndZone() {
        Contractor withActive = newContractor(uniq("Активный"));
        Contractor withDraft = newContractor(uniq("Черновик"));
        Network network = newNetwork();
        Network otherNetwork = newNetwork();
        ServiceZone zone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));

        // активный договор в network + zone
        Contract active = newContract(withActive, network, Set.of(zone.id()));
        active.activate(clock.now());
        contracts.save(active);
        // черновой договор в той же сети — не должен попадать в выборку
        newContract(withDraft, network, Set.of(zone.id()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(5));

        var byNetwork = contractors.findContractorIdsWithActiveContract(network.id(), null);
        assertThat(byNetwork).containsExactly(withActive.id());

        var byZone = contractors.findContractorIdsWithActiveContract(null, zone.id());
        assertThat(byZone).containsExactly(withActive.id());

        var both = contractors.findContractorIdsWithActiveContract(otherNetwork.id(), zone.id());
        assertThat(both).isEmpty();

        PageSlice<Contractor> page = contractors.search(
                new ContractorCriteria(zone.id(), null, EntityStatus.ACTIVE), PageRequest.of(0, 10));
        assertThat(page.content()).extracting(Contractor::id).containsExactly(withActive.id());

        // пустая страница: зона без активных договоров
        PageSlice<Contractor> empty = contractors.search(
                new ContractorCriteria(null, otherNetwork.id(), null), PageRequest.of(0, 10));
        assertThat(empty.content()).isEmpty();
        assertThat(empty.total()).isZero();
    }

    @Test
    void save_slaPolicyRoundTrip() {
        String code = uniq("SLA");
        SlaPolicy saved = slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), code, "Политика",
                Priority.HIGH, 15, 60, 240, null, clock.now()));

        var loaded = slaPolicies.findById(saved.id());
        assertThat(loaded).isPresent();
        assertThat(loaded.get().code()).isEqualTo(code);
        assertThat(loaded.get().reactionMinutes()).isEqualTo(15);

        assertThat(slaPolicies.existsByCode(code, null)).isTrue();
        assertThat(slaPolicies.existsByCode(code, saved.id())).isFalse();
    }

    @Test
    void slaPolicyLookupPort_findByIdFoundAndNotFound() {
        SlaPolicy saved = slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), uniq("SLA"), "Политика",
                Priority.MEDIUM, 30, 90, 360, null, clock.now()));

        var found = slaPolicyLookup.findById(saved.id());
        assertThat(found).isPresent();
        SlaPolicySnapshot snapshot = found.get();
        assertThat(snapshot.id()).isEqualTo(saved.id());
        assertThat(snapshot.code()).isEqualTo(saved.code());
        assertThat(snapshot.priority()).isEqualTo("MEDIUM");
        assertThat(snapshot.reactionMinutes()).isEqualTo(30);

        assertThat(slaPolicyLookup.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void slaPolicyLookupPort_findByPriorityReturnsFirstCreatedByOrder() {
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(10));
        SlaPolicy first = slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), uniq("SLA"), "Первая",
                Priority.CRITICAL, 10, 20, 30, null, clock.now()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(10));
        slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), uniq("SLA"), "Вторая",
                Priority.CRITICAL, 40, 50, 60, null, clock.now()));
        TestClockConfiguration.CLOCK.advance(Duration.ofMillis(10));
        slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), uniq("SLA"), "Другая",
                Priority.LOW, 70, 80, 90, null, clock.now()));

        // БД общая: сверяем с первой страницей того же порядка сортировки (createdAt, id)
        UUID expectedFirst = slaPolicies.search(Priority.CRITICAL, PageRequest.of(0, 1))
                .content().iterator().next().id();

        var byPriority = slaPolicyLookup.findByPriority("CRITICAL");
        assertThat(byPriority).isPresent();
        assertThat(byPriority.get().id()).isEqualTo(expectedFirst);

        // среди «критичных» наших две, и первая по порядку — «Первая» (если сидов старше нет)
        var secondLookup = slaPolicyLookup.findByPriority("CRITICAL");
        assertThat(secondLookup).isPresent();

        // неизвестный приоритет → пусто
        assertThat(slaPolicyLookup.findByPriority("UNKNOWN")).isEmpty();
        assertThat(slaPolicyLookup.findByPriority(null)).isEmpty();
    }

    @Test
    void search_slaPoliciesByPriorityAndEmptyPage() {
        slaPolicies.save(SlaPolicy.create(UUID.randomUUID(), uniq("SLA"), "Политика",
                Priority.LOW, 120, 240, 480, null, clock.now()));

        PageSlice<SlaPolicy> byPriority = slaPolicies.search(Priority.LOW, PageRequest.of(0, 50));
        assertThat(byPriority.content()).allMatch(p -> p.priority() == Priority.LOW);
        assertThat(byPriority.total()).isGreaterThanOrEqualTo(1);

        PageSlice<SlaPolicy> empty = slaPolicies.search(Priority.CRITICAL, PageRequest.of(500, 50));
        assertThat(empty.content()).isEmpty();
    }

    @Test
    void contractZoneLookupPort_coversStoreOnlyWithActiveContractAndMatchingZone() {
        Contractor covered = newContractor(uniq("ООО Покрытый"));
        Contractor uncovered = newContractor(uniq("ООО Непокрытый"));
        Network network = newNetwork();
        ServiceZone zone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        ServiceZone otherZone = zones.save(ServiceZone.create(UUID.randomUUID(), uniq("zone"), null, clock.now()));
        ru.storeops.core.directory.domain.Store store = stores.save(
                ru.storeops.core.directory.domain.Store.create(UUID.randomUUID(), network.id(), zone.id(),
                        uniq("st"), "Магазин", null, null, null, "Europe/Moscow", clock.now()));
        ru.storeops.core.directory.domain.Store otherZoneStore = stores.save(
                ru.storeops.core.directory.domain.Store.create(UUID.randomUUID(), network.id(), otherZone.id(),
                        uniq("st"), "Магазин другой зоны", null, null, null, "Europe/Moscow", clock.now()));

        // черновик не покрывает
        Contract draft = newContract(covered, network, java.util.Set.of(zone.id()));
        assertThat(contractZoneLookup.contractCoversStore(covered.id(), store.id())).isFalse();

        // активный договор в сети магазина, покрывающий его зону
        draft.activate(clock.now());
        contracts.save(draft);
        assertThat(contractZoneLookup.contractCoversStore(covered.id(), store.id())).isTrue();

        // другая зона того же магазина сети не покрыта договором
        assertThat(contractZoneLookup.contractCoversStore(covered.id(), otherZoneStore.id())).isFalse();

        // подрядчик без договора
        assertThat(contractZoneLookup.contractCoversStore(uncovered.id(), store.id())).isFalse();

        // несуществующие id
        assertThat(contractZoneLookup.contractCoversStore(UUID.randomUUID(), store.id())).isFalse();
        assertThat(contractZoneLookup.contractCoversStore(null, null)).isFalse();
    }
}
