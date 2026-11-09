package ru.storeops.core.identity.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.storeops.core.identity.application.InvalidTokenException;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.FixedClock;

class JwtTokenAdapterTest {

    private static final String SECRET = Base64.getEncoder()
            .encodeToString("unit-test-secret-at-least-32-bytes!!".getBytes());

    private final FixedClock clock = FixedClock.at("2026-11-09T10:00:00Z");
    private JwtTokenAdapter adapter;

    private final CurrentUser user = new CurrentUser(
            UUID.fromString("11111111-1111-1111-1111-111111111111"),
            "dispatcher1", "Диспетчер Первый",
            Set.of(Role.DISPATCHER),
            UUID.fromString("22222222-2222-2222-2222-222222222222"),
            null, null);

    @BeforeEach
    void setUp() {
        adapter = new JwtTokenAdapter(props(60), clock);
    }

    @Test
    void issuesAndDecodesRoundTrip() {
        String token = adapter.issue(user);
        CurrentUser decoded = adapter.decode(token);

        assertThat(decoded.userId()).isEqualTo(user.userId());
        assertThat(decoded.username()).isEqualTo(user.username());
        assertThat(decoded.fullName()).isEqualTo(user.fullName());
        assertThat(decoded.roles()).containsExactlyInAnyOrder(Role.DISPATCHER);
        assertThat(decoded.networkId()).isEqualTo(user.networkId());
        assertThat(decoded.contractorId()).isNull();
    }

    @Test
    void rejectsExpiredToken() {
        String token = adapter.issue(user);
        clock.advance(Duration.ofMinutes(61));

        assertThatThrownBy(() -> adapter.decode(token))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("истёк");
    }

    @Test
    void tokenValidJustBeforeExpiry() {
        String token = adapter.issue(user);
        clock.advance(Duration.ofMinutes(59));

        assertThat(adapter.decode(token).userId()).isEqualTo(user.userId());
    }

    @Test
    void rejectsTamperedToken() {
        String token = adapter.issue(user);
        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"hacker\"}".getBytes()) + "." + parts[2];

        assertThatThrownBy(() -> adapter.decode(tampered))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsGarbageToken() {
        assertThatThrownBy(() -> adapter.decode("garbage"))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void rejectsTokenFromOtherIssuer() {
        String token = adapter.issue(user);
        JwtTokenAdapter otherIssuer = new JwtTokenAdapter(
                new JwtProperties(SECRET, "https://attacker.example", 60), clock);

        assertThatThrownBy(() -> otherIssuer.decode(token))
                .isInstanceOf(InvalidTokenException.class);
    }

    private JwtProperties props(long ttlMinutes) {
        return new JwtProperties(SECRET, "https://storeops.core", ttlMinutes);
    }
}
