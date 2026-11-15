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
import ru.storeops.core.directory.application.SensorService;
import ru.storeops.core.directory.application.dto.SensorUpsert;
import ru.storeops.core.directory.application.dto.SensorView;
import ru.storeops.core.shared.application.PageResponse;

/** GET/POST /api/sensors, GET/PATCH /api/sensors/{id}. */
@RestController
@RequestMapping("/api/sensors")
public class SensorController {

    private final SensorService service;

    public SensorController(SensorService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<SensorView> list(
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) UUID equipmentId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(storeId, equipmentId, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<SensorView> create(@Valid @RequestBody SensorUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    SensorView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    SensorView update(@PathVariable UUID id, @Valid @RequestBody SensorUpsert request) {
        return service.update(id, request);
    }

    /** Архивация датчика (ADMIN или NETWORK_MANAGER своей сети); идемпотентна. */
    @PostMapping("/{id}/archive")
    SensorView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
