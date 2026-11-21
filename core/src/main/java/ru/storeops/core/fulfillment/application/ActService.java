package ru.storeops.core.fulfillment.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.port.ActRepository;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainEvent;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Acts: scoped list/get for all participants, confirmation by ADMIN/DISPATCHER/OPERATIONS_HEAD;
 * since W6 (2026-11-21) CONTRACTOR_MANAGER confirms own acts (DRAFT → CONFIRMED,
 * act.confirmed — будущий экспорт в 1С).
 */
@Service
public class ActService {

    private final ActRepository acts;
    private final CurrentUserPort currentUserPort;
    private final ClockPort clock;
    private final EventPublisher events;

    public ActService(ActRepository acts,
                      CurrentUserPort currentUserPort,
                      ClockPort clock,
                      EventPublisher events) {
        this.acts = acts;
        this.currentUserPort = currentUserPort;
        this.clock = clock;
        this.events = events;
    }

    public record ConfirmCommand(BigDecimal amount) {
    }

    /** List with forced scope: подрядчик — свои; сеть — по сети; директор — по магазину. */
    @Transactional(readOnly = true)
    public Page<Act> search(ActRepository.ActFilter requested, Pageable pageable) {
        CurrentUser user = currentUserPort.require();
        return acts.search(effectiveScope(user, requested), pageable);
    }

    @Transactional(readOnly = true)
    public Act get(UUID actId) {
        CurrentUser user = currentUserPort.require();
        Act act = requireAct(actId);
        if (!canSee(user, act)) {
            throw new AccessDeniedException("Нет доступа к акту");
        }
        return act;
    }

    /** DRAFT → CONFIRMED; amount from the request optionally finalizes the sum.
     *  Решение владельца 2026-11-21 (W6): CONTRACTOR_MANAGER подтверждает только свой акт
     *  (чужой — 404, как скоуп чтения; служебные роли — без скоупа). */
    @Transactional
    public Act confirm(UUID actId, ConfirmCommand command) {
        CurrentUser user = currentUserPort.requireRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD,
                Role.CONTRACTOR_MANAGER);
        Act act = requireAct(actId);
        boolean staffConfirmer = user.hasAnyRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD);
        if (!staffConfirmer && !user.isContractorUser()) {
            throw new AccessDeniedException("Подтверждение акта недоступно");
        }
        if (!staffConfirmer && !user.contractorId().equals(act.contractorId())) {
            throw NotFoundException.of("Акт", actId);
        }
        act.confirm(command == null ? null : command.amount(), user.userId(), clock.now());
        acts.save(act);

        Map<String, Object> payload = new HashMap<>();
        payload.put("workOrderId", act.workOrderId().toString());
        payload.put("actId", act.id().toString());
        payload.put("actNumber", act.number());
        payload.put("amount", act.amount());
        payload.put("confirmedBy", user.userId().toString());
        events.publish(new DomainEvent(UUID.randomUUID(), clock.now(), "act", act.id(),
                "act.confirmed", payload));
        return act;
    }

    /** Contractor scope wins, then network, then store; staff roles use the request as-is. */
    private ActRepository.ActFilter effectiveScope(CurrentUser user, ActRepository.ActFilter requested) {
        UUID contractorId = requested.contractorId();
        UUID networkId = requested.networkId();
        UUID storeId = requested.storeId();
        if (user.contractorId() != null) {
            contractorId = user.contractorId();
        } else if (user.hasRole(Role.NETWORK_MANAGER) && user.networkId() != null) {
            networkId = user.networkId();
        } else if (user.hasRole(Role.STORE_DIRECTOR) && user.storeId() != null) {
            storeId = user.storeId();
        }
        return new ActRepository.ActFilter(requested.status(), contractorId, networkId, storeId,
                requested.createdFrom(), requested.createdTo());
    }

    private boolean canSee(CurrentUser user, Act act) {
        if (user.hasAnyRole(Role.ADMIN, Role.DISPATCHER, Role.OPERATIONS_HEAD)) {
            return true;
        }
        if (user.contractorId() != null) {
            return user.contractorId().equals(act.contractorId());
        }
        if (user.hasRole(Role.NETWORK_MANAGER)) {
            return user.networkId() != null && user.networkId().equals(act.networkId());
        }
        if (user.hasRole(Role.STORE_DIRECTOR)) {
            return user.storeId() != null && user.storeId().equals(act.storeId());
        }
        return false;
    }

    private Act requireAct(UUID actId) {
        return acts.findById(actId).orElseThrow(() -> NotFoundException.of("Акт", actId));
    }
}
