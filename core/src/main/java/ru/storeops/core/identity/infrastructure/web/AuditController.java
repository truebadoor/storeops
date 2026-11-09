package ru.storeops.core.identity.infrastructure.web;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.identity.application.AuditQueryService;
import ru.storeops.core.identity.domain.AuditSearchCriteria;
import ru.storeops.core.identity.infrastructure.web.dto.AuditEntryView;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.SortOrder;

/**
 * audit: журнал (read-only) — ADMIN, DISPATCHER, OPERATIONS_HEAD.
 * Фильтры entityType/entityId/action/networkId/from/to + пагинация.
 */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

    private final AuditQueryService auditQueryService;

    public AuditController(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    @GetMapping
    public PageResponse<AuditEntryView> list(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {

        SortOrder[] orders = UserController.parseSort(sort, "occurredAt", Sort.Direction.DESC);
        var pageable = PageRequest.of(page, size, orders);
        var pageResult = auditQueryService.search(
                new AuditSearchCriteria(entityType, entityId, action, networkId, from, to),
                pageable);
        return PageResponse.from(pageResult, AuditEntryView::from);
    }
}
