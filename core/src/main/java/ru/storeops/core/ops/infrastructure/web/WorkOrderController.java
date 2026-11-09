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
import ru.storeops.core.ops.application.WorkOrderService;
import ru.storeops.core.ops.application.dto.AssignRequest;
import ru.storeops.core.ops.application.dto.CancelRequest;
import ru.storeops.core.ops.application.dto.CloseRequest;
import ru.storeops.core.ops.application.dto.ReassignRequest;
import ru.storeops.core.ops.application.dto.WorkOrderCreateRequest;
import ru.storeops.core.ops.application.dto.WorkOrderView;
import ru.storeops.core.ops.domain.IncidentFilter;
import ru.storeops.core.ops.domain.Priority;
import ru.storeops.core.ops.domain.StatusHistoryEntry;
import ru.storeops.core.ops.domain.WorkOrderFilter;
import ru.storeops.core.ops.domain.WorkOrderOrigin;
import ru.storeops.core.ops.domain.WorkOrderStatus;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.SortOrder;

/**
 * REST нарядов (тег work-orders по OpenAPI). Переходы check-in / submit / acceptance —
 * HTTP-слой fulfillment, вызывающий WorkOrderPort.
 */
@RestController
@RequestMapping("/api/work-orders")
public class WorkOrderController {

    private final WorkOrderService service;

    public WorkOrderController(WorkOrderService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<WorkOrderView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) UUID equipmentId,
            @RequestParam(required = false) UUID contractorId,
            @RequestParam(required = false) UUID technicianId,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false, defaultValue = "false") boolean overdueOnly,
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        WorkOrderFilter filter = new WorkOrderFilter(
                status == null ? null : EnumParser.parse(WorkOrderStatus.class, status, "status"),
                origin == null ? null : EnumParser.parse(WorkOrderOrigin.class, origin, "origin"),
                networkId, storeId, equipmentId, contractorId, technicianId,
                priority == null ? null : EnumParser.parse(Priority.class, priority, "priority"),
                overdueOnly, q);
        return service.list(filter, new PageRequest(page, size, List.of(SortOrder.desc("createdAt"))));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public WorkOrderView create(@Valid @RequestBody WorkOrderCreateRequest request) {
        return service.create(request);
    }

    @GetMapping("/{id}")
    public WorkOrderView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/{id}/history")
    public List<StatusHistoryEntry> history(@PathVariable UUID id) {
        return service.history(id);
    }

    @PostMapping("/{id}/assign")
    public WorkOrderView assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request) {
        return service.assign(id, request);
    }

    @PostMapping("/{id}/reassign")
    public WorkOrderView reassign(@PathVariable UUID id, @Valid @RequestBody ReassignRequest request) {
        return service.reassign(id, request);
    }

    @PostMapping("/{id}/cancel")
    public WorkOrderView cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
        return service.cancel(id, request.reason());
    }

    @PostMapping("/{id}/acknowledge")
    public WorkOrderView acknowledge(@PathVariable UUID id) {
        return service.acknowledge(id);
    }

    @PostMapping("/{id}/en-route")
    public WorkOrderView enRoute(@PathVariable UUID id) {
        return service.enRoute(id);
    }

    @PostMapping("/{id}/close")
    public WorkOrderView close(@PathVariable UUID id, @RequestBody(required = false) CloseRequest request) {
        return service.close(id, request);
    }
}
