package ru.storeops.core.contracting.infrastructure.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.contracting.application.ContractService;
import ru.storeops.core.contracting.application.dto.ContractUpsert;
import ru.storeops.core.contracting.application.dto.ContractView;
import ru.storeops.core.contracting.domain.ContractStatus;
import ru.storeops.core.shared.application.PageResponse;

/** GET/POST /api/contracts, GET/PATCH /api/contracts/{id}, PUT /{id}/zones, POST /{id}/activate, /{id}/terminate. */
@RestController
@RequestMapping("/api/contracts")
public class ContractController {

    private final ContractService service;

    public ContractController(ContractService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<ContractView> list(
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID contractorId,
            @RequestParam(required = false) ContractStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(networkId, contractorId, status, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<ContractView> create(@Valid @RequestBody ContractUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    ContractView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    ContractView update(@PathVariable UUID id, @Valid @RequestBody ContractUpsert request) {
        return service.update(id, request);
    }

    /** Тело: {"zoneIds": [uuid...]}. */
    @PutMapping("/{id}/zones")
    ContractView replaceZones(@PathVariable UUID id,
                              @org.springframework.web.bind.annotation.RequestBody ZonesRequest request) {
        return service.replaceZones(id,
                request.zoneIds() == null ? Set.of() : new java.util.LinkedHashSet<>(request.zoneIds()));
    }

    @PostMapping("/{id}/activate")
    ContractView activate(@PathVariable UUID id) {
        return service.activate(id);
    }

    @PostMapping("/{id}/terminate")
    ContractView terminate(@PathVariable UUID id) {
        return service.terminate(id);
    }

    public record ZonesRequest(List<UUID> zoneIds) {
    }
}
