package ru.storeops.core.fulfillment.application;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.application.port.StoreLookupPort;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.AttachmentKind;
import ru.storeops.core.fulfillment.domain.ChecklistAnswer;
import ru.storeops.core.fulfillment.domain.ChecklistEntry;
import ru.storeops.core.fulfillment.domain.CoordinateSource;
import ru.storeops.core.fulfillment.domain.PartConsumption;
import ru.storeops.core.fulfillment.domain.Visit;
import ru.storeops.core.fulfillment.domain.VisitStatus;
import ru.storeops.core.fulfillment.domain.port.AttachmentRepository;
import ru.storeops.core.fulfillment.domain.port.PartConsumptionRepository;
import ru.storeops.core.fulfillment.domain.port.VisitRepository;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.application.port.StoragePort;
import ru.storeops.core.shared.application.port.StoredFile;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Execution use cases: check-in (geofence, idempotency), photos, checklist, parts, submit.
 * Work order state transitions are delegated to the ops context via {@link WorkOrderPort}.
 */
@Service
public class VisitService {

    private final VisitRepository visits;
    private final AttachmentRepository attachments;
    private final PartConsumptionRepository parts;
    private final WorkOrderPort workOrderPort;
    private final StoreLookupPort storeLookupPort;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher events;
    private final StoragePort storage;
    private final int checkinRadiusM;

    public VisitService(VisitRepository visits,
                        AttachmentRepository attachments,
                        PartConsumptionRepository parts,
                        WorkOrderPort workOrderPort,
                        StoreLookupPort storeLookupPort,
                        CurrentUserPort currentUserPort,
                        ClockPort clock,
                        EventPublisher events,
                        StoragePort storage,
                        @Value("${storeops.geo.default-checkin-radius-m:300}") int checkinRadiusM) {
        this.visits = visits;
        this.attachments = attachments;
        this.parts = parts;
        this.workOrderPort = workOrderPort;
        this.storeLookupPort = storeLookupPort;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.events = events;
        this.storage = storage;
        this.checkinRadiusM = checkinRadiusM;
    }

    public record CheckInCommand(Double latitude, Double longitude, String clientOperationId,
                                 CoordinateSource coordinateSource, Double accuracyM) {
    }

    /** @param created false when replayed by clientOperationId (200 instead of 201). */
    public record CheckInResult(Visit visit, boolean created) {
    }

    /**
     * Check-in: creates the visit after the ops transition. Idempotent by clientOperationId
     * (повтор → существующий визит, 200); без него повторный чек-ин → 409.
     */
    @Transactional
    public CheckInResult checkIn(UUID workOrderId, CheckInCommand command) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        if (command.latitude() == null || command.longitude() == null) {
            throw new IllegalArgumentException("Координаты чек-ина обязательны");
        }
        // #180: accuracyM — признак GPS-фикса; вручную введённые координаты «точности» не несут
        if (command.coordinateSource() == CoordinateSource.MANUAL && command.accuracyM() != null) {
            throw new IllegalArgumentException(
                    "accuracyM допустим только для GPS-координат — ручной ввод точности не имеет");
        }

        String clientOperationId = normalized(command.clientOperationId());
        if (clientOperationId != null) {
            var existing = visits.findByClientOperationId(clientOperationId);
            if (existing.isPresent()) {
                Visit visit = existing.get();
                if (!visit.workOrderId().equals(workOrderId) || !visit.technicianId().equals(user.userId())) {
                    throw new AccessDeniedException("Операция чек-ина принадлежит другому наряду или технику");
                }
                return new CheckInResult(visit, false);
            }
        }

        // ops-контекст: статус EN_ROUTE|REOPENED → IN_PROGRESS, актор — назначенный техник (иначе 403/409)
        workOrderPort.checkIn(workOrderId, user.userId());

        if (visits.existsActiveByWorkOrder(workOrderId)) {
            throw new DomainRuleViolationException("Повторный чек-ин по наряду уже выполнен");
        }

        WorkOrderSnapshot snapshot = workOrderPort.snapshot(workOrderId);
        Visit.GeoPoint storeCoordinates = storeLookupPort.findById(snapshot.storeId())
                .map(store -> new Visit.GeoPoint(
                        store.latitude() == null ? null : store.latitude().doubleValue(),
                        store.longitude() == null ? null : store.longitude().doubleValue()))
                .orElse(null);

        Visit visit = Visit.checkIn(UUID.randomUUID(), workOrderId, user.userId(), clientOperationId,
                command.coordinateSource(), command.latitude(), command.longitude(), storeCoordinates,
                checkinRadiusM, clock.now());
        visits.save(visit);

        Map<String, Object> payload = new HashMap<>();
        payload.put("workOrderId", workOrderId.toString());
        payload.put("visitId", visit.id().toString());
        payload.put("geofenceOk", visit.geofenceOk());
        payload.put("distanceM", visit.distanceM());
        payload.put("coordinateSource", visit.coordinateSource().name());
        events.publish(new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.checkin", payload));

        return new CheckInResult(visit, true);
    }

    public record PhotoUpload(String fileName, String contentType, byte[] content) {
    }

    /** Stores the photo via StoragePort ("work-orders/&lt;woId&gt;") and saves the attachment row. */
    @Transactional
    public Attachment uploadPhoto(UUID visitId, String kind, PhotoUpload upload) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        Visit visit = requireVisit(visitId);
        ensureTechnicianOfVisit(user, visit);
        requireVisitNotInterrupted(visit, "загрузка фото невозможна");
        if (visit.status() != VisitStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException("Визит завершён — загрузка фото невозможна");
        }
        AttachmentKind attachmentKind = parsePhotoKind(kind);
        if (upload.content() == null || upload.content().length == 0) {
            throw new IllegalArgumentException("Файл фото пуст");
        }

        WorkOrderSnapshot snapshot = workOrderPort.snapshot(visit.workOrderId());
        String fileName = upload.fileName() == null || upload.fileName().isBlank() ? "photo" : upload.fileName();
        StoredFile stored = storage.store("work-orders/" + snapshot.id(), fileName,
                upload.contentType() == null ? "application/octet-stream" : upload.contentType(),
                new ByteArrayInputStream(upload.content()));

        Attachment attachment = Attachment.create(UUID.randomUUID(), snapshot.id(), visitId,
                attachmentKind, stored.storageKey(), stored.contentType(), stored.sizeBytes(),
                upload.fileName(), user.userId(), clock.now());
        attachments.save(attachment);
        return attachment;
    }

    /** Saves the checklist result validated against the work order template (if present). */
    @Transactional
    public Visit saveChecklist(UUID visitId, List<ChecklistEntry> entries) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        Visit visit = requireVisit(visitId);
        ensureTechnicianOfVisit(user, visit);
        requireVisitNotInterrupted(visit, "чек-лист изменить нельзя");
        WorkOrderSnapshot snapshot = workOrderPort.snapshot(visit.workOrderId());
        visit.saveChecklist(entries == null ? List.of() : entries, snapshot.checklistTemplate());
        visits.save(visit);
        return visit;
    }

    public record PartData(String name, String partCode, BigDecimal quantity, String unit,
                           BigDecimal unitPrice, String comment) {
    }

    @Transactional
    public PartConsumption addPart(UUID visitId, PartData data) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        Visit visit = requireVisit(visitId);
        ensureTechnicianOfVisit(user, visit);
        requireVisitNotInterrupted(visit, "добавление запчастей невозможно");
        if (visit.status() != VisitStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException("Визит завершён — добавление запчастей невозможно");
        }
        PartConsumption part = PartConsumption.create(UUID.randomUUID(), visit.workOrderId(),
                data.name(), data.partCode(), data.quantity(), data.unit(), data.unitPrice(),
                data.comment(), user.userId(), clock.now());
        parts.save(part);
        return part;
    }

    /** Author or DISPATCHER; only while the work order is not yet submitted. */
    @Transactional
    public void deletePart(UUID partId) {
        CurrentUser user = currentUserPort.require();
        PartConsumption part = parts.findById(partId)
                .orElseThrow(() -> NotFoundException.of("Расход запчасти", partId));
        boolean isAuthor = user.userId().equals(part.recordedBy());
        if (!isAuthor && !user.hasRole(Role.DISPATCHER)) {
            throw new AccessDeniedException("Удалить расход запчасти может автор записи или диспетчер");
        }
        WorkOrderSnapshot snapshot = workOrderPort.snapshot(part.workOrderId());
        if (!WorkOrderAccess.PRE_SUBMIT_STATUSES.contains(snapshot.status())) {
            throw new DomainRuleViolationException("Наряд уже сдан — удаление расхода запчасти недоступно");
        }
        parts.deleteById(partId);
    }

    public record SubmitCommand(String comment) {
    }

    /**
     * Submit gate (validations BEFORE the ops transition): ≥1 PHOTO_BEFORE, ≥1 PHOTO_AFTER,
     * checklist filled per the template rule; then visit COMPLETED + wo.submitted event
     * (submit-событие выпускает fulfillment по договорённости).
     */
    @Transactional
    public WorkOrderSnapshot submit(UUID workOrderId, SubmitCommand command) {
        CurrentUser user = currentUserPort.requireRole(Role.TECHNICIAN);
        Visit visit = visits.findActive(workOrderId, user.userId())
                .orElseThrow(() -> new DomainRuleViolationException(
                        "Наряд нельзя сдать: нет активного визита — чек-ин не выполнен"));
        WorkOrderSnapshot snapshot = workOrderPort.snapshot(workOrderId);

        List<Attachment> visitAttachments = attachments.findByVisitId(visit.id());
        List<String> problems = new ArrayList<>();
        if (visitAttachments.stream().noneMatch(a -> a.kind() == AttachmentKind.PHOTO_BEFORE)) {
            problems.add("требуется минимум одно фото ДО работ (PHOTO_BEFORE)");
        }
        if (visitAttachments.stream().noneMatch(a -> a.kind() == AttachmentKind.PHOTO_AFTER)) {
            problems.add("требуется минимум одно фото ПОСЛЕ работ (PHOTO_AFTER)");
        }
        problems.addAll(Visit.checklistProblems(visit.checklistResult(), snapshot.checklistTemplate()));
        if (!problems.isEmpty()) {
            throw new DomainRuleViolationException("Наряд нельзя сдать: " + String.join("; ", problems));
        }

        // ops-контекст: IN_PROGRESS → SUBMITTED (+ RESOLUTION-таймер MET; комментарий — в историю статусов)
        workOrderPort.submit(workOrderId, user.userId(), command.comment());

        visit.complete(clock.now());
        visits.save(visit);

        Map<String, Object> payload = new HashMap<>();
        payload.put("workOrderId", workOrderId.toString());
        payload.put("visitId", visit.id().toString());
        payload.put("technicianId", user.userId().toString());
        events.publish(new DomainEvent(UUID.randomUUID(), clock.now(), "work_order", workOrderId,
                "wo.submitted", payload));

        return workOrderPort.snapshot(workOrderId);
    }

    static AttachmentKind parsePhotoKind(String kind) {
        if (kind == null || kind.isBlank()) {
            throw new IllegalArgumentException("Тип вложения обязателен (PHOTO_BEFORE | PHOTO_AFTER | CHECKLIST_PHOTO)");
        }
        try {
            AttachmentKind parsed = AttachmentKind.valueOf(kind.trim());
            if (parsed == AttachmentKind.DOCUMENT) {
                throw new IllegalArgumentException(
                        "Тип DOCUMENT недоступен через загрузку фото (PHOTO_BEFORE | PHOTO_AFTER | CHECKLIST_PHOTO)");
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Недопустимый тип вложения: %s (допустимо PHOTO_BEFORE | PHOTO_AFTER | CHECKLIST_PHOTO)".formatted(kind));
        }
    }

    private Visit requireVisit(UUID visitId) {
        return visits.findById(visitId).orElseThrow(() -> NotFoundException.of("Визит", visitId));
    }

    /** #285: визит прерван переназначением/отменой наряда — мутации недоступны (для COMPLETED — прежние тексты). */
    private static void requireVisitNotInterrupted(Visit visit, String reason) {
        if (visit.status() == VisitStatus.INTERRUPTED) {
            throw new DomainRuleViolationException("Визит прерван — " + reason);
        }
    }

    private void ensureTechnicianOfVisit(CurrentUser user, Visit visit) {
        if (!visit.technicianId().equals(user.userId())) {
            throw new AccessDeniedException("Визит принадлежит другому технику");
        }
    }

    private static String normalized(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
