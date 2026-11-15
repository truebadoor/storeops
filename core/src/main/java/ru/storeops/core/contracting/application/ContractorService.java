package ru.storeops.core.contracting.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.ContractorUpsert;
import ru.storeops.core.contracting.application.dto.ContractorView;
import ru.storeops.core.contracting.domain.Contractor;
import ru.storeops.core.contracting.domain.ContractorCriteria;
import ru.storeops.core.contracting.domain.ContractorRepository;
import ru.storeops.core.contracting.domain.ContractRepository;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.shared.domain.RussianPlural;

/**
 * Use cases подрядчиков. Запись — ADMIN. Чтение — все внутренние роли;
 * пользователь подрядчика (CONTRACTOR_MANAGER/TECHNICIAN) видит только своего
 * подрядчика: чужой id → 404 (вне скоупа трактуется как «не найден»).
 * Правило архивации: подрядчик с незавершёнными (DRAFT/ACTIVE) договорами не архивируется (409).
 */
@Service
public class ContractorService {

    private final ContractorRepository contractors;
    private final ContractRepository contracts;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public ContractorService(ContractorRepository contractors, ContractRepository contracts,
                             CurrentUserPort currentUser, ClockPort clock) {
        this.contractors = contractors;
        this.contracts = contracts;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public ContractorView create(ContractorUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        if (request.inn() != null && contractors.existsByInn(request.inn(), null)) {
            throw new DomainRuleViolationException("Подрядчик с ИНН '%s' уже существует".formatted(request.inn()));
        }
        Contractor contractor = Contractor.create(UUID.randomUUID(), request.name(), request.inn(),
                request.phone(), request.email(), request.contactPerson(), clock.now());
        return toView(contractors.save(contractor));
    }

    @Transactional
    public ContractorView update(UUID id, ContractorUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        Contractor contractor = load(id);
        if (request.inn() != null && contractors.existsByInn(request.inn(), id)) {
            throw new DomainRuleViolationException("Подрядчик с ИНН '%s' уже существует".formatted(request.inn()));
        }
        contractor.update(request.name(), request.inn(), request.phone(), request.email(),
                request.contactPerson(), clock.now());
        return toView(contractors.save(contractor));
    }

    @Transactional(readOnly = true)
    public ContractorView get(UUID id) {
        CurrentUser user = currentUser.require();
        Contractor contractor = load(id);
        if (user.isContractorUser() && !user.contractorId().equals(id)) {
            throw NotFoundException.of("Подрядчик", id); // вне скоупа подрядчика
        }
        return toView(contractor);
    }

    @Transactional(readOnly = true)
    public PageResponse<ContractorView> list(UUID zoneId, UUID networkId, EntityStatus status,
                                             PageRequest pageRequest) {
        CurrentUser user = currentUser.require();
        if (user.isContractorUser()) {
            // скоуп подрядчика перекрывает фильтры
            var own = contractors.findById(user.contractorId());
            return new PageResponse<>(own.map(ContractorService::toView).stream().toList(),
                    pageRequest.page(), pageRequest.size(), own.isPresent() ? 1 : 0, own.isPresent() ? 1 : 0);
        }
        var slice = contractors.search(new ContractorCriteria(zoneId, networkId, status), pageRequest);
        return PageResponses.from(slice, pageRequest, ContractorService::toView);
    }

    /** Архивация; идемпотентна. Активные договоры (DRAFT/ACTIVE) → 409. */
    @Transactional
    public ContractorView archive(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        Contractor contractor = load(id);
        if (contractor.status() == EntityStatus.ACTIVE) {
            long openContracts = contracts.countNonTerminatedByContractor(id);
            if (openContracts > 0) {
                throw new DomainRuleViolationException("%s: %s — архивация невозможна".formatted(
                        contractor.name(),
                        RussianPlural.count(openContracts, "незавершённый договор",
                                "незавершённых договора", "незавершённых договоров")));
            }
            contractor.archive(clock.now());
            contractors.save(contractor);
        }
        return toView(contractor);
    }

    private Contractor load(UUID id) {
        return contractors.findById(id).orElseThrow(() -> NotFoundException.of("Подрядчик", id));
    }

    static ContractorView toView(Contractor contractor) {
        return new ContractorView(contractor.id(), contractor.name(), contractor.inn(), contractor.phone(),
                contractor.email(), contractor.contactPerson(), contractor.status().name());
    }
}
