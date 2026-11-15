package ru.storeops.core.directory.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.dto.NetworkUpsert;
import ru.storeops.core.directory.application.dto.NetworkView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.Network;
import ru.storeops.core.directory.domain.NetworkCriteria;
import ru.storeops.core.directory.domain.NetworkRepository;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.StoreRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases торговых сетей. Запись — только ADMIN; чтение — любой аутентифицированный
 * (справочники нужны диспетчерам/руководству/подрядчикам для работы с нарядами).
 * Скоупинг чтения списка (#86): пользователь с сетевым скоупом (claim {@code network_id}
 * в JWT, сегодня — NETWORK_MANAGER) видит только свою сеть; прочие роли — все сети.
 * Правило архивации: сеть с активными магазинами не архивируется (409).
 */
@Service
public class NetworkService {

    private final NetworkRepository networks;
    private final StoreRepository stores;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public NetworkService(NetworkRepository networks, StoreRepository stores,
                          CurrentUserPort currentUser, ClockPort clock) {
        this.networks = networks;
        this.stores = stores;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public NetworkView create(NetworkUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        if (networks.existsByCode(request.code(), null)) {
            throw new DomainRuleViolationException("Сеть с кодом '%s' уже существует".formatted(request.code()));
        }
        Network network = Network.create(UUID.randomUUID(), request.code(), request.name(), clock.now());
        return toView(networks.save(network));
    }

    @Transactional
    public NetworkView update(UUID id, NetworkUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        Network network = load(id);
        if (networks.existsByCode(request.code(), id)) {
            throw new DomainRuleViolationException("Сеть с кодом '%s' уже существует".formatted(request.code()));
        }
        network.rename(request.code(), request.name(), clock.now());
        return toView(networks.save(network));
    }

    @Transactional(readOnly = true)
    public NetworkView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<NetworkView> list(EntityStatus status, String q, PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        // Скоупинг по роли (#86): claim network_id != null — пользователь привязан к сети
        // (сегодня это NETWORK_MANAGER) и видит только её; прочие роли — все сети.
        UUID scopedNetworkId = user.networkId();
        return PageResponses.from(
                networks.search(new NetworkCriteria(status, scopedNetworkId, q), pageRequest),
                pageRequest, NetworkService::toView);
    }

    /** Архивация сети. Повторная архивация идемпотентна (200). */
    @Transactional
    public NetworkView archive(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        Network network = load(id);
        if (network.status() == EntityStatus.ACTIVE) {
            long activeStores = stores.countActiveByNetwork(id);
            if (activeStores > 0) {
                throw new DomainRuleViolationException(
                        "Сеть содержит %d активных магазинов — архивация невозможна".formatted(activeStores));
            }
            network.archive(clock.now());
            networks.save(network);
        }
        return toView(network);
    }

    private Network load(UUID id) {
        return networks.findById(id).orElseThrow(() -> NotFoundException.of("Сеть", id));
    }

    static NetworkView toView(Network network) {
        return new NetworkView(network.id(), network.code(), network.name(),
                network.status().name(), network.createdAt());
    }
}
