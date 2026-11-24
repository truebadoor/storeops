package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import ru.storeops.core.ops.application.dto.AcceptanceSnapshot;
import ru.storeops.core.ops.application.dto.AttachmentSnapshot;
import ru.storeops.core.ops.application.dto.PartConsumptionSnapshot;
import ru.storeops.core.ops.application.dto.VisitSnapshot;
import ru.storeops.core.ops.application.port.WorkOrderAggregateLookupPort;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Adapter of {@link WorkOrderAggregateLookupPort} over the visit / part_consumption /
 * acceptance / attachment tables (V1). Consumed by the ops context for the work order
 * detail view. Вложения, привязанные только к визиту (work_order_id IS NULL),
 * подтягиваются join-ом по visit.work_order_id и вкладываются в визиты.
 */
@Component
public class WorkOrderAggregateLookupAdapter implements WorkOrderAggregateLookupPort {

    private static final String DOWNLOAD_URL_PREFIX = "/api/attachments/";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public WorkOrderAggregateLookupAdapter(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public List<VisitSnapshot> visits(UUID workOrderId) {
        List<AttachmentSnapshot> attachments = attachments(workOrderId);
        return jdbc.query("""
                SELECT id, work_order_id, technician_id, client_operation_id, coordinate_source,
                       checkin_at, checkout_at, latitude, longitude, geofence_ok, distance_m,
                       checklist_result, status
                FROM visit WHERE work_order_id = ?
                ORDER BY checkin_at
                """, (rs, i) -> mapVisit(rs, attachments), workOrderId);
    }

    @Override
    public List<PartConsumptionSnapshot> parts(UUID workOrderId) {
        return jdbc.query("""
                SELECT id, work_order_id, name, part_code, quantity, unit, unit_price, comment,
                       recorded_by, created_at
                FROM part_consumption WHERE work_order_id = ?
                ORDER BY created_at
                """, (rs, i) -> new PartConsumptionSnapshot(
                UUID.fromString(rs.getString("id")),
                UUID.fromString(rs.getString("work_order_id")),
                rs.getString("name"),
                rs.getString("part_code"),
                rs.getBigDecimal("quantity"),
                rs.getString("unit"),
                rs.getBigDecimal("unit_price"),
                rs.getString("comment"),
                uuid(rs, "recorded_by"),
                rs.getTimestamp("created_at").toInstant()),
                workOrderId);
    }

    @Override
    public List<AcceptanceSnapshot> acceptances(UUID workOrderId) {
        return jdbc.query("""
                SELECT id, work_order_id, decision, comment, decided_by, decided_at
                FROM acceptance WHERE work_order_id = ?
                ORDER BY decided_at
                """, (rs, i) -> new AcceptanceSnapshot(
                UUID.fromString(rs.getString("id")),
                UUID.fromString(rs.getString("work_order_id")),
                rs.getString("decision"),
                rs.getString("comment"),
                UUID.fromString(rs.getString("decided_by")),
                rs.getTimestamp("decided_at").toInstant()),
                workOrderId);
    }

    @Override
    public List<AttachmentSnapshot> attachments(UUID workOrderId) {
        return jdbc.query("""
                SELECT a.id, a.work_order_id, a.visit_id, a.kind, a.content_type, a.size_bytes,
                       a.original_name, a.uploaded_by, a.uploaded_at
                FROM attachment a
                LEFT JOIN visit v ON v.id = a.visit_id
                WHERE a.work_order_id = ? OR v.work_order_id = ?
                ORDER BY a.uploaded_at
                """, (rs, i) -> new AttachmentSnapshot(
                UUID.fromString(rs.getString("id")),
                uuid(rs, "work_order_id"),
                uuid(rs, "visit_id"),
                rs.getString("kind"),
                rs.getString("content_type"),
                rs.getLong("size_bytes"),
                rs.getString("original_name"),
                uuid(rs, "uploaded_by"),
                rs.getTimestamp("uploaded_at").toInstant(),
                DOWNLOAD_URL_PREFIX + rs.getString("id")),
                workOrderId, workOrderId);
    }

    private VisitSnapshot mapVisit(ResultSet rs, List<AttachmentSnapshot> attachments) throws SQLException {
        UUID visitId = UUID.fromString(rs.getString("id"));
        List<AttachmentSnapshot> visitAttachments = attachments.stream()
                .filter(a -> visitId.equals(a.visitId()))
                .toList();
        return new VisitSnapshot(
                visitId,
                UUID.fromString(rs.getString("work_order_id")),
                UUID.fromString(rs.getString("technician_id")),
                rs.getString("client_operation_id"),
                rs.getString("coordinate_source"),
                rs.getTimestamp("checkin_at").toInstant(),
                rs.getTimestamp("checkout_at") == null ? null : rs.getTimestamp("checkout_at").toInstant(),
                rs.getBigDecimal("latitude") == null ? null : rs.getBigDecimal("latitude").doubleValue(),
                rs.getBigDecimal("longitude") == null ? null : rs.getBigDecimal("longitude").doubleValue(),
                rs.getBoolean("geofence_ok"),
                rs.getInt("distance_m") == 0 && rs.wasNull() ? null : rs.getInt("distance_m"),
                checklistResult(rs),
                rs.getString("status"),
                visitAttachments);
    }

    private List<Map<String, Object>> checklistResult(ResultSet rs) throws SQLException {
        String text = rs.getString("checklist_result");
        return text == null ? null : json.readValue(text, new TypeReference<>() {
        });
    }

    private static UUID uuid(ResultSet rs, String column) throws SQLException {
        String value = rs.getString(column);
        return value == null ? null : UUID.fromString(value);
    }
}
