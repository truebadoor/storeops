package ru.storeops.core.fulfillment.infrastructure.web;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.fulfillment.application.ActService;
import ru.storeops.core.fulfillment.domain.ActStatus;
import ru.storeops.core.fulfillment.domain.port.ActRepository;
import ru.storeops.core.fulfillment.infrastructure.web.dto.ActConfirmRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.ActView;
import ru.storeops.core.shared.application.PageResponse;

/**
 * Act endpoints (tag: acts): scoped list, by id, confirm (ADMIN/DISPATCHER/OPERATIONS_HEAD).
 */
@RestController
public class ActController {

    private final ActService actService;

    ActController(ActService actService) {
        this.actService = actService;
    }

    /** Список актов: подрядчик — свои; сеть — по сети; директор — по магазину; служебные — все. */
    @GetMapping("/api/acts")
    public PageResponse<ActView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID contractorId,
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ActRepository.ActFilter filter = new ActRepository.ActFilter(parseStatus(status),
                contractorId, networkId, storeId, from, to);
        int effectiveSize = size <= 0 ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), effectiveSize,
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.from(actService.search(filter, pageable), ActView::from);
    }

    @GetMapping("/api/acts/{id}")
    public ActView get(@PathVariable UUID id) {
        return ActView.from(actService.get(id));
    }

    /** Подтверждение акта: DRAFT → CONFIRMED (amount опционально — финальная сумма). */
    @PostMapping("/api/acts/{id}/confirm")
    public ActView confirm(@PathVariable UUID id,
                           @RequestBody(required = false) ActConfirmRequest request) {
        return ActView.from(actService.confirm(id, request == null ? null
                : new ActService.ConfirmCommand(request.amount())));
    }

    private static ActStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return ActStatus.valueOf(status.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Недопустимый статус акта: %s (допустимо DRAFT | CONFIRMED | CANCELLED)".formatted(status));
        }
    }
}
