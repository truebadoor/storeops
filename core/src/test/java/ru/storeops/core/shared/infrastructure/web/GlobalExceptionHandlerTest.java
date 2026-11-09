package ru.storeops.core.shared.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.shared.domain.NotFoundException;

/**
 * Unit test of the RFC 7807 error contract through a probe controller.
 */
@WebMvcTest(ExceptionProbeController.class)
@AutoConfigureMockMvc(addFilters = false)   // security chain is covered by identity tests
@Import(GlobalExceptionHandler.class)
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void notFoundMapsToProblem404() throws Exception {
        mockMvc.perform(get("/probe/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("объект отсутствует"));
    }

    @Test
    void domainViolationMapsToProblem409() throws Exception {
        mockMvc.perform(get("/probe/domain-violation"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void accessDeniedMapsToProblem403() throws Exception {
        mockMvc.perform(get("/probe/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void invalidRequestBodyMapsToProblem400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isNotEmpty());
    }

    @Test
    void malformedJsonMapsToProblem400() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unexpectedErrorMapsToProblem500WithoutInternalDetails() throws Exception {
        var result = mockMvc.perform(get("/probe/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Внутренняя ошибка сервера"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("NullPointerException");
    }
}

@RestController
class ExceptionProbeController {

    @GetMapping("/probe/not-found")
    void notFound() {
        throw new NotFoundException("объект отсутствует");
    }

    @GetMapping("/probe/domain-violation")
    void domainViolation() {
        throw new DomainRuleViolationException("недопустимый переход статуса");
    }

    @GetMapping("/probe/access-denied")
    void accessDenied() {
        throw new AccessDeniedException("недостаточно прав");
    }

    @PostMapping("/probe/validate")
    void validate(@jakarta.validation.Valid @RequestBody ProbeRequest request) {
        // no-op: validation errors are the subject of the test
    }

    @GetMapping("/probe/unexpected")
    void unexpected() {
        throw new NullPointerException("boom");
    }

    record ProbeRequest(@NotBlank String name) {
    }
}
