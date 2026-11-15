package ru.storeops.core.directory.infrastructure.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.directory.application.NetworkService;
import ru.storeops.core.directory.application.dto.NetworkUpsert;
import ru.storeops.core.directory.application.dto.NetworkView;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;

/** GET/POST /api/networks, GET/PATCH /api/networks/{id}, POST /api/networks/{id}/archive. */
@RestController
@RequestMapping("/api/networks")
public class NetworkController {

    private final NetworkService service;

    public NetworkController(NetworkService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<NetworkView> list(
            @RequestParam(required = false) EntityStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(status, q, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<NetworkView> create(@Valid @RequestBody NetworkUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    NetworkView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @org.springframework.web.bind.annotation.PatchMapping("/{id}")
    NetworkView update(@PathVariable UUID id, @Valid @RequestBody NetworkUpsert request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/archive")
    NetworkView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
