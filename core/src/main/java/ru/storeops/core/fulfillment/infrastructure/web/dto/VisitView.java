package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.ChecklistEntry;
import ru.storeops.core.fulfillment.domain.CoordinateSource;
import ru.storeops.core.fulfillment.domain.Visit;
import ru.storeops.core.fulfillment.domain.VisitStatus;

/** GET/POST visit representation (openapi: VisitView). */
public record VisitView(
        UUID id,
        UUID workOrderId,
        UUID technicianId,
        String clientOperationId,
        CoordinateSource coordinateSource,
        Instant checkinAt,
        Instant checkoutAt,
        Double latitude,
        Double longitude,
        boolean geofenceOk,
        Integer distanceM,
        List<Map<String, Object>> checklistResult,
        VisitStatus status,
        List<AttachmentView> attachments) {

    public static VisitView from(Visit visit, List<Attachment> attachments) {
        List<Map<String, Object>> checklist = visit.checklistResult() == null ? null
                : visit.checklistResult().stream().map(ChecklistEntry::toMap).toList();
        return new VisitView(
                visit.id(),
                visit.workOrderId(),
                visit.technicianId(),
                visit.clientOperationId(),
                visit.coordinateSource(),
                visit.checkinAt(),
                visit.checkoutAt(),
                visit.latitude(),
                visit.longitude(),
                visit.geofenceOk(),
                visit.distanceM(),
                checklist,
                visit.status(),
                attachments.stream().map(AttachmentView::from).toList());
    }
}
