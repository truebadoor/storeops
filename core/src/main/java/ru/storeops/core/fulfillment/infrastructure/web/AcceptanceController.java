package ru.storeops.core.fulfillment.infrastructure.web;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.fulfillment.application.AcceptanceService;
import ru.storeops.core.fulfillment.domain.AcceptanceDecision;
import ru.storeops.core.fulfillment.infrastructure.web.dto.AcceptanceRequest;
import ru.storeops.core.fulfillment.infrastructure.web.dto.AcceptanceView;
import ru.storeops.core.fulfillment.infrastructure.web.dto.WorkOrderStateView;

/**
 * Acceptance endpoints (tag: acceptance): store director decision + history.
 */
@RestController
public class AcceptanceController {

    private final AcceptanceService acceptanceService;

    AcceptanceController(AcceptanceService acceptanceService) {
        this.acceptanceService = acceptanceService;
    }

    /** Приёмка магазина: ACCEPTED → наряд ACCEPTED + акт DRAFT; REJECTED → наряд REOPENED. */
    @PostMapping("/api/work-orders/{id}/acceptance")
    public WorkOrderStateView decide(@PathVariable UUID id,
                                     @jakarta.validation.Valid @RequestBody AcceptanceRequest request) {
        var snapshot = acceptanceService.decide(id, new AcceptanceService.DecisionCommand(
                parseDecision(request.decision()), request.comment()));
        return WorkOrderStateView.from(snapshot);
    }

    /** История приёмок наряда (после reopen — несколько). */
    @GetMapping("/api/work-orders/{id}/acceptances")
    public List<AcceptanceView> history(@PathVariable UUID id) {
        return acceptanceService.history(id).stream().map(AcceptanceView::from).toList();
    }

    private static AcceptanceDecision parseDecision(String raw) {
        if (raw == null || raw.isBlank()) {
            return null; // @NotBlank уже отработает на DTO; сюда попадает только пустой из сервиса
        }
        try {
            return AcceptanceDecision.valueOf(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Недопустимое решение приёмки: %s (допустимо ACCEPTED | REJECTED)".formatted(raw));
        }
    }
}
