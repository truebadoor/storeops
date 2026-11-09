package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.storeops.core.ops.application.port.ContractZoneLookupPort;

/**
 * Реализация consumer-порта ops {@link ContractZoneLookupPort} силами contracting:
 * проверка «активный договор подрядчика покрывает магазин (сеть + зона)».
 *
 * <p>Join по схеме V1 (contract + contract_zone + store) — cross-context read-only
 * чтение в рамках модульного монолита; StoreSnapshot published language не содержит
 * service_zone_id, поэтому проверка выполняется одним SQL (шаблон согласован
 * с координатором). Заменяет coordinator-заглушку JdbcContractZoneLookupAdapter.
 */
@Component
public class ContractZoneLookupAdapter implements ContractZoneLookupPort {

    private static final String SQL = """
            SELECT COUNT(*)
            FROM contract c
            JOIN contract_zone cz ON cz.contract_id = c.id
            JOIN store s ON s.service_zone_id = cz.service_zone_id
            WHERE c.contractor_id = ?
              AND c.status = 'ACTIVE'
              AND c.network_id = s.network_id
              AND s.id = ?
              AND c.valid_from <= CURRENT_DATE
              AND c.valid_until >= CURRENT_DATE
            """;

    private final JdbcTemplate jdbcTemplate;

    public ContractZoneLookupAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean contractCoversStore(UUID contractorId, UUID storeId) {
        if (contractorId == null || storeId == null) {
            return false;
        }
        Integer matches = jdbcTemplate.queryForObject(SQL, Integer.class, contractorId, storeId);
        return matches != null && matches > 0;
    }
}
