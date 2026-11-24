package ru.storeops.core.fulfillment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import ru.storeops.core.fulfillment.domain.ChecklistEntry;
import ru.storeops.core.fulfillment.domain.Visit;
import ru.storeops.core.fulfillment.domain.VisitStatus;

/** JPA model of {@code visit}; jsonb checklist_result as list of maps. */
@Entity
@Table(name = "visit")
public class VisitEntity {

    @Id
    private UUID id;

    @Column(name = "work_order_id", nullable = false)
    private UUID workOrderId;

    @Column(name = "technician_id", nullable = false)
    private UUID technicianId;

    @Column(name = "client_operation_id")
    private String clientOperationId;

    @Column(name = "coordinate_source", nullable = false)
    private String coordinateSource;

    @Column(name = "checkin_at", nullable = false)
    private Instant checkinAt;

    @Column(name = "checkout_at")
    private Instant checkoutAt;

    @Column(name = "latitude", precision = 9, scale = 6)
    private java.math.BigDecimal latitude;

    @Column(name = "longitude", precision = 9, scale = 6)
    private java.math.BigDecimal longitude;

    @Column(name = "geofence_ok", nullable = false)
    private boolean geofenceOk;

    @Column(name = "distance_m")
    private Integer distanceM;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "checklist_result", columnDefinition = "jsonb")
    private List<Map<String, Object>> checklistResult;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected VisitEntity() {
    }

    static VisitEntity fromDomain(Visit visit, Instant updatedAt) {
        VisitEntity entity = new VisitEntity();
        entity.id = visit.id();
        entity.createdAt = updatedAt;
        entity.apply(visit, updatedAt);
        return entity;
    }

    void apply(Visit visit, Instant updatedAt) {
        this.workOrderId = visit.workOrderId();
        this.technicianId = visit.technicianId();
        this.clientOperationId = visit.clientOperationId();
        this.coordinateSource = visit.coordinateSource().name();
        this.checkinAt = visit.checkinAt();
        this.checkoutAt = visit.checkoutAt();
        this.latitude = java.math.BigDecimal.valueOf(visit.latitude());
        this.longitude = java.math.BigDecimal.valueOf(visit.longitude());
        this.geofenceOk = visit.geofenceOk();
        this.distanceM = visit.distanceM();
        this.checklistResult = toMaps(visit.checklistResult());
        this.status = visit.status().name();
        this.updatedAt = updatedAt;
    }

    Visit toDomain() {
        return Visit.rehydrate(id, workOrderId, technicianId, clientOperationId,
                ru.storeops.core.fulfillment.domain.CoordinateSource.valueOf(coordinateSource),
                checkinAt, checkoutAt,
                latitude == null ? 0d : latitude.doubleValue(),
                longitude == null ? 0d : longitude.doubleValue(),
                geofenceOk, distanceM, toEntries(checklistResult),
                VisitStatus.valueOf(status));
    }

    private static List<Map<String, Object>> toMaps(List<ChecklistEntry> entries) {
        if (entries == null) {
            return null;
        }
        List<Map<String, Object>> maps = new ArrayList<>();
        for (ChecklistEntry entry : entries) {
            maps.add(entry.toMap());
        }
        return maps;
    }

    private static List<ChecklistEntry> toEntries(List<Map<String, Object>> maps) {
        if (maps == null) {
            return null;
        }
        List<ChecklistEntry> entries = new ArrayList<>();
        for (Map<String, Object> map : maps) {
            entries.add(ChecklistEntry.fromMap(map));
        }
        return entries;
    }
}
