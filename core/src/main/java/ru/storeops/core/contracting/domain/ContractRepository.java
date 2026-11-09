package ru.storeops.core.contracting.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория договоров (вместе с зонами обслуживания). */
public interface ContractRepository {

    /** Сохраняет договор и его зоны (полная замена набора зон). */
    Contract save(Contract contract);

    Optional<Contract> findById(UUID id);

    boolean existsByNetworkAndNumber(UUID networkId, String number, UUID excludeId);

    PageSlice<Contract> search(ContractCriteria criteria, PageRequest pageRequest);

    /** Есть ли у подрядчика договор в статусе DRAFT или ACTIVE (правило архивации подрядчика). */
    long countNonTerminatedByContractor(UUID contractorId);
}
