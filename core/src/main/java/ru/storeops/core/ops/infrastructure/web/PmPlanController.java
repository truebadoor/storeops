package ru.storeops.core.ops.infrastructure.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.ops.application.EnumParser;
import ru.storeops.core.ops.application.PmPlanService;
import ru.storeops.core.ops.application.dto.GenerateRequest;
import ru.storeops.core.ops.application.dto.PmPlanUpsertRequest;
import ru.storeops.core.ops.application.dto.PmPlanView;
import ru.storeops.core.ops.application.dto.WorkOrderView;
import ru.storeops.core.ops.domain.PmPlanFilter;
import ru.storeops.core.ops.domain.PmPlanKind;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.SortOrder;

/** REST ППР-планов (тег pm-plans по OpenAPI) + ручная генерация нарядов. */
@RestController
@RequestMapping("/api/pm-plans")
public class PmPlanController {

    private final PmPlanService service;

    public PmPlanController(PmPlanService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<PmPlanView> list(
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        PmPlanFilter filter = new PmPlanFilter(networkId, isActive,
                kind == null ? null : EnumParser.parse(PmPlanKind.class, kind, "kind"));
        return service.list(filter, new PageRequest(page, size, List.of(SortOrder.desc("createdAt"))));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PmPlanView create(@Valid @RequestBody PmPlanUpsertRequest request) {
        return service.create(request);
    }

    @GetMapping("/{id}")
    public PmPlanView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PatchMapping("/{id}")
    public PmPlanView update(@PathVariable UUID id, @Valid @RequestBody PmPlanUpsertRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/archive")
    public PmPlanView archive(@PathVariable UUID id) {
        return service.archive(id);
    }

    @PostMapping("/{id}/generate")
    public List<WorkOrderView> generate(@PathVariable UUID id,
                                        @RequestBody(required = false) GenerateRequest request) {
        return service.generate(id, request == null ? new GenerateRequest(null, null, null) : request);
    }
}
