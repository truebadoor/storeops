package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.storeops.core.ops.application.dto.ActSnapshot;
import ru.storeops.core.ops.application.port.ActLookupPort;

/**
 * Adapter of {@link ActLookupPort} over the act table (V1 + V130 scope columns).
 * Consumed by the ops context for the work order detail view.
 */
@Component
public class ActLookupAdapter implements ActLookupPort {

    private final JdbcTemplate jdbc;

    public ActLookupAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ActSnapshot> findByWorkOrderId(UUID workOrderId) {
        var rows = jdbc.query("""
                SELECT id, number, amount, currency, status, created_at, confirmed_at
                FROM act WHERE work_order_id = ?
                """, (rs, i) -> new ActSnapshot(
                UUID.fromString(rs.getString("id")),
                rs.getString("number"),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("confirmed_at") == null ? null : rs.getTimestamp("confirmed_at").toInstant()),
                workOrderId);
        return rows.stream().findFirst();
    }
}
