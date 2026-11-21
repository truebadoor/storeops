package ru.storeops.core.identity.application;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.identity.domain.UserRepository;
import ru.storeops.core.identity.domain.UserSearchCriteria;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUserPort;
import ru.storeops.core.shared.application.port.EventPublisher;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;
import ru.storeops.core.shared.domain.Role;

/**
 * Use cases управления пользователями:
 * create/patch — только ADMIN; read (список/по id) — ADMIN и DISPATCHER
 * (диспетчеру нужен справочник для назначения техников);
 * с W6 (решение владельца 2026-11-21) CONTRACTOR_MANAGER читает список только
 * своих пользователей (contractorId фильтр подменяется своим — contractor scope wins).
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final CurrentUserPort currentUserPort;
    private final EventPublisher eventPublisher;
    private final ClockPort clock;

    public UserService(UserRepository userRepository, PasswordHasher passwordHasher,
                       CurrentUserPort currentUserPort, EventPublisher eventPublisher,
                       ClockPort clock) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.currentUserPort = currentUserPort;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public User create(RegisterUserCommand command) {
        var actor = currentUserPort.requireRole(Role.ADMIN);
        ensureUsernameFree(command.username(), null);
        ensureEmailFree(command.email(), null);

        var user = User.register(
                UUID.randomUUID(),
                command.username(),
                passwordHasher.encode(command.password()),
                command.fullName(),
                command.email(),
                command.phone(),
                command.roles(),
                command.networkId(),
                command.storeId(),
                command.contractorId(),
                clock.now());
        userRepository.save(user);
        publishEvents(user, actor.userId(), actor.username());
        return user;
    }

    @Transactional
    public User get(UUID id) {
        currentUserPort.requireRole(Role.ADMIN, Role.DISPATCHER);
        return userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));
    }

    @Transactional
    public Page<User> search(UserSearchCriteria criteria, ru.storeops.core.shared.application.PageRequest request) {
        var user = currentUserPort.require();
        if (user.hasRole(Role.CONTRACTOR_MANAGER)) {
            if (!user.isContractorUser()) {
                throw new AccessDeniedException("Роль CONTRACTOR_MANAGER требует привязки к подрядчику");
            }
            // contractor scope wins: список подменяется своим подрядчиком, чужой фильтр не выдаёт чужих
            var scoped = new UserSearchCriteria(criteria.role(), criteria.networkId(), user.contractorId(),
                    criteria.isActive());
            return userRepository.search(scoped, request.toPageable());
        }
        currentUserPort.requireRole(Role.ADMIN, Role.DISPATCHER);
        return userRepository.search(criteria, request.toPageable());
    }

    @Transactional
    public User patch(UUID id, UpdateUserCommand command) {
        var actor = currentUserPort.requireRole(Role.ADMIN);
        var user = userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));

        if (command.email() != null) {
            ensureEmailFree(command.email(), id);
        }

        user.updateProfile(command.fullName(), command.email(), command.phone(), clock.now());
        if (command.roles() != null) {
            user.assignRoles(command.roles(), clock.now());
        }
        user.changeScope(command.networkId(), command.storeId(), command.contractorId(), clock.now());
        if (command.password() != null) {
            user.changePassword(passwordHasher.encode(command.password()), clock.now());
        }
        if (command.isActive() != null && command.isActive() != user.isActive()) {
            if (command.isActive()) {
                user.activate(clock.now());
            } else {
                user.deactivate(clock.now());
            }
        }

        userRepository.save(user);
        publishEvents(user, actor.userId(), actor.username());
        return user;
    }

    private void ensureUsernameFree(String username, UUID exceptId) {
        if (username != null && userRepository.existsByUsername(username, exceptId)) {
            throw new DomainRuleViolationException(
                    "Пользователь с логином «" + username + "» уже существует");
        }
    }

    private void ensureEmailFree(String email, UUID exceptId) {
        if (email != null && !email.isBlank() && userRepository.existsByEmail(email, exceptId)) {
            throw new DomainRuleViolationException(
                    "Пользователь с email «" + email + "» уже существует");
        }
    }

    /** Публикация накопленных агрегатом событий в outbox (в той же транзакции). */
    private void publishEvents(User user, UUID actorUserId, String actorUsername) {
        var events = user.pullDomainEvents();
        if (events.isEmpty()) {
            return;
        }
        var enriched = events.stream()
                .map(event -> withActor(event, actorUserId, actorUsername))
                .toList();
        eventPublisher.publish(enriched.toArray(new ru.storeops.core.shared.domain.DomainEvent[0]));
    }

    private ru.storeops.core.shared.domain.DomainEvent withActor(
            ru.storeops.core.shared.domain.DomainEvent event, UUID actorUserId, String actorUsername) {
        var payload = new java.util.LinkedHashMap<String, Object>(event.payload());
        if (actorUserId != null) {
            payload.put("actorUserId", actorUserId.toString());
        }
        if (actorUsername != null) {
            payload.put("actorUsername", actorUsername);
        }
        return new ru.storeops.core.shared.domain.DomainEvent(
                event.eventId(), event.occurredAt(), event.aggregateType(),
                event.aggregateId(), event.type(), payload);
    }
}
