package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ru.storeops.core.contracting.application.port.ContractorLookupPort;

/**
 * Реализация published-language порта {@link ContractorLookupPort} для ops:
 * имя подрядчика для WorkOrderView.contractorName (список и карточка наряда).
 */
@Component
public class ContractorLookupAdapter implements ContractorLookupPort {

    private final ContractorJpaRepository jpa;

    public ContractorLookupAdapter(ContractorJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<String> findNameById(UUID contractorId) {
        return jpa.findById(contractorId).map(ContractorEntity::name);
    }
}
