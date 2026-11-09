package ru.storeops.core.contracting.infrastructure.web;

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
import ru.storeops.core.contracting.application.ContractorService;
import ru.storeops.core.contracting.application.dto.ContractorUpsert;
import ru.storeops.core.contracting.application.dto.ContractorView;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.shared.application.PageResponse;

/**
 * GET/POST /api/contractors, GET/PATCH /api/contractors/{id} (по контракту openapi)
 * + POST /api/contractors/{id}/archive (архивация вместо удаления — расширение контракта).
 */
@RestController
@RequestMapping("/api/contractors")
public class ContractorController {

    private final ContractorService service;

    public ContractorController(ContractorService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<ContractorView> list(
            @RequestParam(required = false) UUID zoneId,
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) EntityStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(zoneId, networkId, status, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<ContractorView> create(@Valid @RequestBody ContractorUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    ContractorView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    ContractorView update(@PathVariable UUID id, @Valid @RequestBody ContractorUpsert request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/archive")
    ContractorView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
