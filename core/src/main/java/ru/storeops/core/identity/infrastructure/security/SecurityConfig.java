package ru.storeops.core.identity.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;
import ru.storeops.core.identity.application.TokenPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.infrastructure.web.security.ProblemJsonAccessDeniedHandler;
import ru.storeops.core.shared.infrastructure.web.security.ProblemJsonAuthenticationEntryPoint;

/**
 * Stateless resource-server security: self-issued JWT (TokenPort), problem+json on
 * auth failures. Replacement with Keycloak/OIDC touches only this package.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public JwtTokenAdapter jwtTokenAdapter(JwtProperties properties, ClockPort clockPort) {
        return new JwtTokenAdapter(properties, clockPort);
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtTokenAdapter tokenAdapter) {
        return tokenAdapter.decoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            JwtTokenAdapter tokenAdapter,
            ObjectMapper objectMapper) throws Exception {

        var entryPoint = new ProblemJsonAuthenticationEntryPoint(objectMapper);
        var deniedHandler = new ProblemJsonAccessDeniedHandler(objectMapper);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/auth/login",
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .decoder(jwtDecoder)
                                .jwtAuthenticationConverter(new JwtToCurrentUserConverter(tokenAdapter))));
        return http.build();
    }
}
