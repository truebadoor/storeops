package ru.storeops.core.ops.infrastructure.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.ops.application.EnumParser;
import ru.storeops.core.ops.application.IncidentService;
import ru.storeops.core.ops.application.dto.CancelRequest;
import ru.storeops.core.ops.application.dto.IncidentCreateRequest;
import ru.storeops.core.ops.application.dto.IncidentView;
import ru.storeops.core.ops.domain.IncidentFilter;
import ru.storeops.core.ops.domain.IncidentStatus;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.SortOrder;

/** REST инцидентов (тег incidents по OpenAPI). */
@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService service;

    public IncidentController(IncidentService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<IncidentView> list(
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        IncidentFilter filter = new IncidentFilter(networkId, storeId,
                status == null ? null : EnumParser.parse(IncidentStatus.class, status, "status"),
                priority == null ? null : EnumParser.parse(Priority.class, priority, "priority"),
                q);
        return service.list(filter, new PageRequest(page, size, List.of(SortOrder.desc("createdAt"))));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public IncidentView create(@Valid @RequestBody IncidentCreateRequest request) {
        return service.create(request);
    }

    @GetMapping("/{id}")
    public IncidentView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/{id}/cancel")
    public IncidentView cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
        return service.cancel(id, request);
    }
}
