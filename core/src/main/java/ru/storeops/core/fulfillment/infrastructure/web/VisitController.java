package ru.storeops.core.fulfillment.infrastructure.web;

import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ru.storeops.core.fulfillment.application.VisitService;
import ru.storeops.core.fulfillment.domain.Attachment;
import ru.storeops.core.fulfillment.domain.ChecklistAnswer;
import ru.storeops.core.fulfillment.domain.CoordinateSource;
import ru.storeops.core.fulfillment.domain.ChecklistEntry;
import ru.storeops.core.fulfillment.domain.PartConsumption;
import ru.storeops.core.fulfillment.domain.Visit;
import ru.storeops.core.fulfillment.domain.port.AttachmentRepository;
import ru.storeops.core.fulfillment.infrastructure.web.dto.AttachmentView;
import ru.storeops.core.fulfillment.infrastructure.web.dto.CheckInRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.ChecklistUpdateRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.PartConsumptionRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.PartConsumptionView;
import ru.storeops.core.fulfillment.infrastructure.web.dto.SubmitRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.VisitView;
import ru.storeops.core.fulfillment.infrastructure.web.dto.WorkOrderStateView;

/**
 * Execution endpoints (tag: visits): check-in, photos, checklist, parts, submit.
 */
@RestController
public class VisitController {

    private final VisitService visitService;
    private final AttachmentRepository attachments;

    VisitController(VisitService visitService, AttachmentRepository attachments) {
        this.visitService = visitService;
        this.attachments = attachments;
    }

    /** Чек-ин: 201 — визит создан; 200 — идемпотентный повтор по clientOperationId. */
    @PostMapping("/api/work-orders/{id}/check-in")
    public ResponseEntity<VisitView> checkIn(@PathVariable UUID id,
                                             @Valid @RequestBody CheckInRequest request) {
        var result = visitService.checkIn(id, new VisitService.CheckInCommand(
                request.latitude(), request.longitude(), request.clientOperationId(),
                CoordinateSource.parse(request.source()), request.accuracyM()));
        List<Attachment> visitAttachments = attachments.findByVisitId(result.visit().id());
        VisitView body = VisitView.from(result.visit(), visitAttachments);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(body);
    }

    /** Загрузка фото визита (multipart/form-data: file + kind). */
    @PostMapping(value = "/api/visits/{visitId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentView> uploadPhoto(@PathVariable UUID visitId,
                                                      @RequestPart("file") MultipartFile file,
                                                      @RequestParam("kind") String kind) throws IOException {
        Attachment attachment = visitService.uploadPhoto(visitId, kind, new VisitService.PhotoUpload(
                file.getOriginalFilename(), file.getContentType(), file.getBytes()));
        return ResponseEntity.status(HttpStatus.CREATED).body(AttachmentView.from(attachment));
    }

    /** Сохранение результата чек-листа визита. */
    @PutMapping("/api/visits/{visitId}/checklist")
    public VisitView saveChecklist(@PathVariable UUID visitId,
                                   @Valid @RequestBody ChecklistUpdateRequest request) {
        List<ChecklistEntry> entries = request.items().stream()
                .map(item -> new ChecklistEntry(item.id(), item.label(), ChecklistAnswer.parse(item.answer()), item.comment()))
                .toList();
        Visit visit = visitService.saveChecklist(visitId, entries);
        return VisitView.from(visit, attachments.findByVisitId(visit.id()));
    }

    /** Добавление расхода запчасти. */
    @PostMapping("/api/visits/{visitId}/parts")
    public ResponseEntity<PartConsumptionView> addPart(@PathVariable UUID visitId,
                                                       @Valid @RequestBody PartConsumptionRequest request) {
        PartConsumption part = visitService.addPart(visitId, new VisitService.PartData(
                request.name(), request.partCode(), request.quantity(), request.unit(),
                request.unitPrice(), request.comment()));
        return ResponseEntity.status(HttpStatus.CREATED).body(PartConsumptionView.from(part));
    }

    /** Удаление расхода запчасти (автор или DISPATCHER, только до submit наряда). */
    @DeleteMapping("/api/parts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePart(@PathVariable UUID id) {
        visitService.deletePart(id);
    }

    /** Сдача наряда: валидации фото/чек-листа, затем переход ops IN_PROGRESS → SUBMITTED. */
    @PostMapping("/api/work-orders/{id}/submit")
    public WorkOrderStateView submit(@PathVariable UUID id,
                                     @RequestBody(required = false) @Valid SubmitRequest request) {
        var snapshot = visitService.submit(id,
                new VisitService.SubmitCommand(request == null ? null : request.comment()));
        return WorkOrderStateView.from(snapshot);
    }
}
