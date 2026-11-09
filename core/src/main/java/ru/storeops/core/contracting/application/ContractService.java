package ru.storeops.core.contracting.application;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.ContractUpsert;
import ru.storeops.core.contracting.application.dto.ContractView;
import ru.storeops.core.contracting.domain.Contractor;
import ru.storeops.core.contracting.domain.ContractorRepository;
import ru.storeops.core.contracting.domain.Contract;
import ru.storeops.core.contracting.domain.ContractCriteria;
import ru.storeops.core.contracting.domain.ContractRepository;
import ru.storeops.core.contracting.domain.ContractStatus;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases договоров. Запись — ADMIN. Чтение — внутренние роли; пользователь подрядчика
 * видит только договоры своего подрядчика (скоуп перекрывает фильтры, чужой id → 404).
 * Инварианты: valid_until >= valid_from; активация требует ≥1 зону и неистёкший срок;
 * контрагент/сеть договора меняются только в черновике.
 *
 * <p>Ссылки на сеть/сервисные зоны проверяются на уровне БД (FK contract.network_id → network,
 * contract_zone.service_zone_id → service_zone); нарушение FK маппится в 409
 * («Нарушение целостности данных»). Cross-context lookup-порт для network/zone — пробел
 * published language (см. отчёт).
 */
@Service
public class ContractService {

    private final ContractRepository contracts;
    private final ContractorRepository contractors;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public ContractService(ContractRepository contracts, ContractorRepository contractors,
                           CurrentUserPort currentUser, ClockPort clock) {
        this.contracts = contracts;
        this.contractors = contractors;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public ContractView create(ContractUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        requireContractorUsable(request.contractorId());
        if (contracts.existsByNetworkAndNumber(request.networkId(), request.number(), null)) {
            throw duplicate(request.number());
        }
        Contract contract = Contract.create(UUID.randomUUID(), request.contractorId(), request.networkId(),
                request.number(), request.validFrom(), request.validUntil(), clock.now());
        contract.replaceZones(dedup(request.zoneIds()), clock.now());
        return toView(contracts.save(contract));
    }

    @Transactional
    public ContractView update(UUID id, ContractUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        Contract contract = load(id);
        if (contract.status() != ContractStatus.DRAFT
                && (!contract.contractorId().equals(request.contractorId())
                        || !contract.networkId().equals(request.networkId()))) {
            throw new DomainRuleViolationException(
                    "Смена подрядчика/сети допустима только для договора в статусе DRAFT");
        }
        requireContractorUsable(request.contractorId());
        if (contracts.existsByNetworkAndNumber(request.networkId(), request.number(), id)) {
            throw duplicate(request.number());
        }
        contract.update(request.number(), request.validFrom(), request.validUntil(), clock.now());
        if (request.zoneIds() != null) {
            contract.replaceZones(dedup(request.zoneIds()), clock.now());
        }
        return toView(contracts.save(contract));
    }

    @Transactional(readOnly = true)
    public ContractView get(UUID id) {
        CurrentUser user = currentUser.require();
        Contract contract = load(id);
        if (user.isContractorUser() && !user.contractorId().equals(contract.contractorId())) {
            throw NotFoundException.of("Договор", id); // вне скоупа подрядчика
        }
        return toView(contract);
    }

    @Transactional(readOnly = true)
    public PageResponse<ContractView> list(UUID networkId, UUID contractorId, ContractStatus status,
                                           PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        UUID effectiveContractorId = contractorId;
        if (user.isContractorUser()) {
            effectiveContractorId = user.contractorId(); // скоуп подрядчика перекрывает фильтр
        }
        PageSlice<Contract> slice = contracts.search(
                new ContractCriteria(networkId, effectiveContractorId, status), pageRequest);
        return PageResponses.from(slice, pageRequest, ContractService::toView);
    }

    /** PUT /api/contracts/{id}/zones — замена набора зон обслуживания. */
    @Transactional
    public ContractView replaceZones(UUID id, Set<UUID> zoneIds) {
        currentUser.requireRole(Role.ADMIN);
        Contract contract = load(id);
        contract.replaceZones(new LinkedHashSet<>(zoneIds), clock.now());
        return toView(contracts.save(contract));
    }

    /** Активация DRAFT → ACTIVE; требует ≥1 зону и неистёкший срок действия. */
    @Transactional
    public ContractView activate(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        Contract contract = load(id);
        if (contract.validUntil().isBefore(LocalDate.ofInstant(clock.now(), clock.zone()))) {
            throw new DomainRuleViolationException("Срок действия договора истёк — активация невозможна");
        }
        contract.activate(clock.now());
        return toView(contracts.save(contract));
    }

    /** Расторжение DRAFT|ACTIVE → TERMINATED; идемпотентно. */
    @Transactional
    public ContractView terminate(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        Contract contract = load(id);
        contract.terminate(clock.now());
        return toView(contracts.save(contract));
    }

    private void requireContractorUsable(UUID contractorId) {
        Contractor contractor = contractors.findById(contractorId)
                .orElseThrow(() -> NotFoundException.of("Подрядчик", contractorId));
        if (contractor.status() == EntityStatus.ARCHIVED) {
            throw new DomainRuleViolationException("Подрядчик архивирован — договор оформить нельзя");
        }
    }

    private static Set<UUID> dedup(List<UUID> zoneIds) {
        return zoneIds == null ? Set.of() : new LinkedHashSet<>(zoneIds);
    }

    private static DomainRuleViolationException duplicate(String number) {
        return new DomainRuleViolationException(
                "Договор с номером '%s' уже существует в этой сети".formatted(number));
    }

    private Contract load(UUID id) {
        return contracts.findById(id).orElseThrow(() -> NotFoundException.of("Договор", id));
    }

    static ContractView toView(Contract contract) {
        return new ContractView(contract.id(), contract.contractorId(), contract.networkId(),
                contract.number(), contract.validFrom(), contract.validUntil(),
                contract.status().name(), contract.zoneIds().stream().sorted().toList());
    }
}
