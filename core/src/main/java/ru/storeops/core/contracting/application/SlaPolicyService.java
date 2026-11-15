package ru.storeops.core.contracting.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.SlaPolicyUpsert;
import ru.storeops.core.contracting.application.dto.SlaPolicyView;
import ru.storeops.core.contracting.application.port.PmPlanUsagePort;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.contracting.domain.Priority;
import ru.storeops.core.contracting.domain.SlaPolicy;
import ru.storeops.core.contracting.domain.SlaPolicyRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases SLA-политик. Запись — ADMIN (дубликат code → 409); чтение — любой
 * аутентифицированный (политики нужны диспетчерам/подрядчикам для нарядов).
 * Инвариант: reaction/arrival/resolution минуты строго больше нуля (домен + CHECK в БД).
 */
@Service
public class SlaPolicyService {

    private final SlaPolicyRepository policies;
    private final PmPlanUsagePort pmPlanUsage;
    private final CurrentUserPort currentUser;
    private final ClockPort clock;

    public SlaPolicyService(SlaPolicyRepository policies, PmPlanUsagePort pmPlanUsage,
                            CurrentUserPort currentUser, ClockPort clock) {
        this.policies = policies;
        this.pmPlanUsage = pmPlanUsage;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public SlaPolicyView create(SlaPolicyUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        if (policies.existsByCode(request.code(), null)) {
            throw new DomainRuleViolationException(
                    "SLA-политика с кодом '%s' уже существует".formatted(request.code()));
        }
        SlaPolicy policy = SlaPolicy.create(UUID.randomUUID(), request.code(), request.name(),
                request.priority(), request.reactionMinutes(), request.arrivalMinutes(),
                request.resolutionMinutes(), request.workingHours(), clock.now());
        return toView(policies.save(policy));
    }

    @Transactional
    public SlaPolicyView update(UUID id, SlaPolicyUpsert request) {
        currentUser.requireRole(Role.ADMIN);
        SlaPolicy policy = load(id);
        if (policies.existsByCode(request.code(), id)) {
            throw new DomainRuleViolationException(
                    "SLA-политика с кодом '%s' уже существует".formatted(request.code()));
        }
        policy.update(request.code(), request.name(), request.priority(), request.reactionMinutes(),
                request.arrivalMinutes(), request.resolutionMinutes(), request.workingHours(), clock.now());
        return toView(policies.save(policy));
    }

    @Transactional(readOnly = true)
    public SlaPolicyView get(UUID id) {
        currentUser.require();
        return toView(load(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<SlaPolicyView> list(Priority priority, PageRequest pageRequest) {
        currentUser.require();
        PageSlice<SlaPolicy> slice = policies.search(priority, pageRequest);
        return PageResponses.from(slice, pageRequest, SlaPolicyService::toView);
    }

    /**
     * Архивация SLA-политики (ADMIN); идемпотентна. 409, если на политику ссылаются
     * активные (isActive) ППР-планы — иначе их расписание останется без нормативов.
     */
    @Transactional
    public SlaPolicyView archive(UUID id) {
        currentUser.requireRole(Role.ADMIN);
        SlaPolicy policy = load(id);
        if (policy.status() == EntityStatus.ACTIVE) {
            long activePlans = pmPlanUsage.countActiveBySlaPolicy(id);
            if (activePlans > 0) {
                throw new DomainRuleViolationException(
                        "На SLA-политику ссылаются %d активных ППР-планов — архивация невозможна"
                                .formatted(activePlans));
            }
            policy.archive(clock.now());
            policies.save(policy);
        }
        return toView(policy);
    }

    private SlaPolicy load(UUID id) {
        return policies.findById(id).orElseThrow(() -> NotFoundException.of("SLA-политика", id));
    }

    static SlaPolicyView toView(SlaPolicy policy) {
        return new SlaPolicyView(policy.id(), policy.code(), policy.name(), policy.priority(),
                policy.reactionMinutes(), policy.arrivalMinutes(), policy.resolutionMinutes(),
                policy.workingHours(), policy.status().name());
    }
}
