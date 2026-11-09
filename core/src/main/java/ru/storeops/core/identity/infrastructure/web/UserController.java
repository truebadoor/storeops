package ru.storeops.core.identity.infrastructure.web;

import java.net.URI;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.identity.application.RegisterUserCommand;
import ru.storeops.core.identity.application.UpdateUserCommand;
import ru.storeops.core.identity.application.UserService;
import ru.storeops.core.identity.domain.User;
import ru.storeops.core.identity.domain.UserSearchCriteria;
import ru.storeops.core.identity.infrastructure.web.dto.UserPatch;
import ru.storeops.core.identity.infrastructure.web.dto.UserUpsert;
import ru.storeops.core.identity.infrastructure.web.dto.UserView;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.PageResponse;
import ru.storeops.core.shared.application.SortOrder;
import ru.storeops.core.shared.domain.Role;

/**
 * users: список/чтение — ADMIN, DISPATCHER (справочник для назначения техников);
 * создание/изменение — только ADMIN. Тонкий контроллер: только HTTP ↔ DTO.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public PageResponse<UserView> list(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UUID networkId,
            @RequestParam(required = false) UUID contractorId,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {

        var pageable = PageRequest.of(page, size, parseSort(sort, "username", Sort.Direction.ASC));
        var pageResult = userService.search(new UserSearchCriteria(role, networkId, contractorId, isActive), pageable);
        return PageResponse.from(pageResult, UserView::from);
    }

    @PostMapping
    public ResponseEntity<UserView> create(@Valid @RequestBody UserUpsert request) {
        User user = userService.create(new RegisterUserCommand(
                request.username(), request.password(), request.fullName(),
                request.email(), request.phone(), request.roles(),
                request.networkId(), request.storeId(), request.contractorId()));
        return ResponseEntity
                .created(URI.create("/api/users/" + user.id()))
                .body(UserView.from(user));
    }

    @GetMapping("/{id}")
    public UserView get(@PathVariable UUID id) {
        return UserView.from(userService.get(id));
    }

    @PatchMapping("/{id}")
    public UserView patch(@PathVariable UUID id, @Valid @RequestBody UserPatch request) {
        User user = userService.patch(id, new UpdateUserCommand(
                request.fullName(), request.email(), request.phone(), request.password(),
                request.roles(), request.networkId(), request.storeId(), request.contractorId(),
                request.isActive()));
        return UserView.from(user);
    }

    /** sort=field:asc|desc (openapi-конвенция); по умолчанию username asc. */
    static SortOrder[] parseSort(String sort, String defaultField, Sort.Direction defaultDirection) {
        if (sort == null || sort.isBlank()) {
            return new SortOrder[]{new SortOrder(defaultField, defaultDirection)};
        }
        String[] parts = sort.split(":", 2);
        Sort.Direction direction = parts.length == 2 && "desc".equalsIgnoreCase(parts[1].trim())
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        return new SortOrder[]{new SortOrder(parts[0].trim(), direction)};
    }
}
