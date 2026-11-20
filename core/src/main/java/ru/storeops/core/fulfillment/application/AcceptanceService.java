package ru.storeops.core.fulfillment.application;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Acceptance;
import ru.storeops.core.fulfillment.domain.AcceptanceDecision;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.port.AcceptanceRepository;
import ru.storeops.core.fulfillment.domain.port.ActRepository;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.Role;

/**
 * Store acceptance of a submitted work order: ACCEPTED → ops accept + DRAFT act (act.created);
 * REJECTED → ops reject (наряд станет REOPENED — C-контекст).
 */
@Service
public class AcceptanceService {

    private final AcceptanceRepository acceptances;
    private final ActRepository acts;
    private final WorkOrderPort workOrderPort;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher events;

    public AcceptanceService(AcceptanceRepository acceptances,
                             ActRepository acts,
                             WorkOrderPort workOrderPort,
                             CurrentUserPort currentUserPort,
                             ClockPort clock,
                             EventPublisher events) {
        this.acceptances = acceptances;
        this.acts = acts;
        this.workOrderPort = workOrderPort;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.events = events;
    }

    public record DecisionCommand(AcceptanceDecision decision, String comment) {
    }

    @Transactional
    public WorkOrderSnapshot decide(UUID workOrderId, DecisionCommand command) {
        CurrentUser user = currentUserPort.requireRole(Role.STORE_DIRECTOR);
        if (command.decision() == null) {
            throw new IllegalArgumentException("Решение приёмки обязательно (ACCEPTED | REJECTED)");
        }
        if (command.decision() == AcceptanceDecision.REJECTED
                && (command.comment() == null || command.comment().isBlank())) {
            throw new IllegalArgumentException("При отклонении наряда обязательно укажите причину");
        }
        WorkOrderSnapshot snapshot = workOrderPort.snapshot(workOrderId);
        if (user.storeId() == null || !user.storeId().equals(snapshot.storeId())) {
            throw new AccessDeniedException(
                    "Приёмка доступна только директору магазина, к которому относится наряд");
        }
        var now = clock.now();

        switch (command.decision()) {
            case ACCEPTED -> {
                // ops-контекст: SUBMITTED → ACCEPTED (иначе — DomainRuleViolationException → 409)
                workOrderPort.accept(workOrderId, user.userId());
                Act act = createDraftAct(workOrderId, snapshot, now);
                events.publish(new DomainEvent(UUID.randomUUID(), now, "act", act.id(),
                        "act.created", actPayload(act)));
            }
            case REJECTED -> {
                // ops-контекст: SUBMITTED → REOPENED, перезапуск RESOLUTION-таймера
                workOrderPort.reject(workOrderId, user.userId(), command.comment());
            }
        }

        acceptances.save(Acceptance.create(UUID.randomUUID(), workOrderId, command.decision(),
                command.comment(), user.userId(), now));

        return workOrderPort.snapshot(workOrderId);
    }

    /** Acceptance history (после reopen — несколько решений). */
    @Transactional(readOnly = true)
    public List<Acceptance> history(UUID workOrderId) {
        CurrentUser user = currentUserPort.require();
        WorkOrderSnapshot snapshot = workOrderPort.snapshot(workOrderId);
        if (!WorkOrderAccess.canRead(user, snapshot)) {
            throw new AccessDeniedException("Нет доступа к наряду");
        }
        return acceptances.findByWorkOrderId(workOrderId);
    }

    /** DRAFT act: number ACT-YYYY-NNNNNN from act_number_seq, amount=0, scope from the snapshot. */
    private Act createDraftAct(UUID workOrderId, WorkOrderSnapshot snapshot, java.time.Instant now) {
        int year = LocalDate.ofInstant(now, clock.zone()).getYear();
        long sequence = acts.nextNumberValue();
        Act act = Act.createDraft(UUID.randomUUID(), workOrderId,
                "ACT-%04d-%06d".formatted(year, sequence),
                snapshot.networkId(), snapshot.contractorId(), snapshot.storeId(), now);
        acts.save(act);
        return act;
    }

    private Map<String, Object> actPayload(Act act) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("workOrderId", act.workOrderId().toString());
        payload.put("actId", act.id().toString());
        payload.put("actNumber", act.number());
        payload.put("amount", act.amount());
        return payload;
    }
}
