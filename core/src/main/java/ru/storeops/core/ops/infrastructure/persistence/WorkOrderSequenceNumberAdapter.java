package ru.storeops.core.ops.infrastructure.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.storeops.core.ops.application.port.WorkOrderNumberPort;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Номера нарядов WO-YYYY-NNNNNN из sequence wo_number_seq (V1).
 * Уникальность гарантируется UNIQUE-констрейнтом и последовательностью БД.
 */
@Component
class WorkOrderSequenceNumberAdapter implements WorkOrderNumberPort {

    private final JdbcTemplate jdbcTemplate;
    private final ClockPort clock;

    WorkOrderSequenceNumberAdapter(JdbcTemplate jdbcTemplate, ClockPort clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public String next() {
        Long value = jdbcTemplate.queryForObject("SELECT nextval('wo_number_seq')", Long.class);
        if (value == null) {
            throw new IllegalStateException("nextval('wo_number_seq') не вернул значение");
        }
        return "WO-%d-%06d".formatted(clock.now().atZone(clock.zone()).getYear(), value);
    }
}
