package ru.storeops.core.identity.infrastructure.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;

/**
 * Security chain contract: problem+json 401 on missing/garbage tokens, authenticated
 * requests pass the filter, public endpoints stay public.
 */
@AutoConfigureMockMvc
class SecurityIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenAdapter tokenAdapter;

    @Test
    void unauthenticatedRequestGetsProblemJson401() throws Exception {
        mockMvc.perform(get("/api/work-orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Требуется аутентификация"));
    }

    @Test
    void garbageTokenGetsProblemJson401() throws Exception {
        mockMvc.perform(get("/api/work-orders").header("Authorization", "Bearer garbage-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenPassesTheSecurityLayer() throws Exception {
        var dispatcher = new CurrentUser(UUID.randomUUID(), "dispatcher", "Диспетчер",
                Set.of(Role.DISPATCHER), UUID.randomUUID(), null, null);
        String token = tokenAdapter.issue(dispatcher);

        // security пропускает аутентифицированного; /api/work-orders реализован контекстом ops
        mockMvc.perform(get("/api/work-orders").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void problemJsonContentTypeOnAuthFailure() throws Exception {
        var result = mockMvc.perform(get("/api/work-orders"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        String contentType = result.getResponse().getContentType();
        org.assertj.core.api.Assertions.assertThat(contentType)
                .contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }
}
