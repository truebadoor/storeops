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
import ru.storeops.core.directory.application.ServiceZoneService;
import ru.storeops.core.directory.application.dto.ServiceZoneUpsert;
import ru.storeops.core.directory.application.dto.ServiceZoneView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.shared.application.PageResponse;

/** GET/POST /api/service-zones, GET/PATCH /api/service-zones/{id}. */
@RestController
@RequestMapping("/api/service-zones")
public class ServiceZoneController {

    private final ServiceZoneService service;

    public ServiceZoneController(ServiceZoneService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<ServiceZoneView> list(
            @RequestParam(required = false) EntityStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(status, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<ServiceZoneView> create(@Valid @RequestBody ServiceZoneUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    ServiceZoneView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    ServiceZoneView update(@PathVariable UUID id, @Valid @RequestBody ServiceZoneUpsert request) {
        return service.update(id, request);
    }

    /** Архивация зоны (ADMIN); идемпотентна, 409 при активных магазинах зоны. */
    @PostMapping("/{id}/archive")
    ServiceZoneView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
