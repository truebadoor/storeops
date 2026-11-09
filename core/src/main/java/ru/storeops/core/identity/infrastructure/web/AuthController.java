package ru.storeops.core.identity.infrastructure.web;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.identity.application.AuthService;
import ru.storeops.core.identity.application.InvalidCredentialsException;
import ru.storeops.core.identity.application.LoginCommand;
import ru.storeops.core.identity.application.LoginResult;
import ru.storeops.core.identity.infrastructure.web.dto.CurrentUserView;
import ru.storeops.core.identity.infrastructure.web.dto.LoginRequest;
import ru.storeops.core.identity.infrastructure.web.dto.LoginResponse;
import ru.storeops.core.shared.application.port.CurrentUserPort;

/**
 * auth: POST /auth/login (публичный), GET /api/me (по Bearer-токену).
 * Тонкий контроллер: только HTTP ↔ DTO.
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final CurrentUserPort currentUserPort;

    public AuthController(AuthService authService, CurrentUserPort currentUserPort) {
        this.authService = authService;
        this.currentUserPort = currentUserPort;
    }

    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        LoginResult result = authService.login(new LoginCommand(request.username(), request.password()));
        return new LoginResponse(result.token(), CurrentUserView.from(result.user()));
    }

    @GetMapping("/api/me")
    public CurrentUserView me() {
        return CurrentUserView.from(currentUserPort.require());
    }

    /** Неверные учётные данные / отключённая запись → 401 problem+json (RFC 7807). */
    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail unauthorized(InvalidCredentialsException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }
}
