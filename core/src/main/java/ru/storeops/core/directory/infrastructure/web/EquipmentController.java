package ru.storeops.core.directory.infrastructure.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.directory.application.EquipmentService;
import ru.storeops.core.directory.application.dto.EquipmentUpsert;
import ru.storeops.core.directory.application.dto.EquipmentView;
import ru.storeops.core.directory.domain.EquipmentKind;
import ru.storeops.core.directory.domain.EquipmentStatus;
import ru.storeops.core.shared.application.PageResponse;

/**
 * GET/POST /api/equipment, GET/PATCH /api/equipment/{id} (по контракту)
 * + POST /api/equipment/{id}/archive (архивация вместо удаления — расширение контракта).
 * История нарядов оборудования — /api/work-orders?equipmentId= (контекст ops, не здесь).
 */
@RestController
@RequestMapping("/api/equipment")
public class EquipmentController {

    private final EquipmentService service;

    public EquipmentController(EquipmentService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<EquipmentView> list(
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) EquipmentKind kind,
            @RequestParam(required = false) EquipmentStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(storeId, kind, status, q, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<EquipmentView> create(@Valid @RequestBody EquipmentUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    EquipmentView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    EquipmentView update(@PathVariable UUID id, @Valid @RequestBody EquipmentUpsert request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/archive")
    EquipmentView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
