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
import ru.storeops.core.contracting.application.SlaPolicyService;
import ru.storeops.core.contracting.application.dto.SlaPolicyUpsert;
import ru.storeops.core.contracting.application.dto.SlaPolicyView;
import ru.storeops.core.contracting.domain.Priority;
import ru.storeops.core.shared.application.PageResponse;

/** GET/POST /api/sla-policies, GET/PATCH /api/sla-policies/{id}. */
@RestController
@RequestMapping("/api/sla-policies")
public class SlaPolicyController {

    private final SlaPolicyService service;

    public SlaPolicyController(SlaPolicyService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<SlaPolicyView> list(
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) List<String> sort) {
        return service.list(priority, WebPageRequests.parse(page, size, sort));
    }

    @PostMapping
    ResponseEntity<SlaPolicyView> create(@Valid @RequestBody SlaPolicyUpsert request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/{id}")
    SlaPolicyView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    SlaPolicyView update(@PathVariable UUID id, @Valid @RequestBody SlaPolicyUpsert request) {
        return service.update(id, request);
    }

    /** Архивация SLA-политики (ADMIN); идемпотентна, 409 при активных ППР-планах. */
    @PostMapping("/{id}/archive")
    SlaPolicyView archive(@PathVariable UUID id) {
        return service.archive(id);
    }
}
