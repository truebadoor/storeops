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
import ru.storeops.core.directory.application.StoreService;
import ru.storeops.core.directory.application.dto.StoreUpsert;
import ru.storeops.core.directory.application.dto.StoreView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.shared.application.PageResponse;

/**
 * GET/POST /api/stores, GET/PATCH /api/stores/{id} (по контракту openapi)
 * + POST /api/stores/{id}/archive (архивация вместо удаления — расширение контракта,
 * см. отчёт).
 */
@RestController
@RequestMapping("/api/stores")
public class StoreController {

    private final StoreService service;

    public StoreController(StoreService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<StoreView> list(
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID zoneId,
            @RequestParam(required = false) EntityStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(networkId, zoneId, status, q, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<StoreView> create(@Valid @RequestBody StoreUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    StoreView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    StoreView update(@PathVariable UUID id, @Valid @RequestBody StoreUpsert request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/archive")
    StoreView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
