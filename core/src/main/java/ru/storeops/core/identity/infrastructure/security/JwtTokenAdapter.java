package ru.storeops.core.identity.infrastructure.security;



import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import ru.storeops.core.identity.application.InvalidTokenException;
import ru.storeops.core.identity.application.TokenPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;

/**
 * Self-issued HS256 JWT implementation of {@link TokenPort}.
 *
 * <p>Claims: {@code sub}=user id, {@code preferred_username}, {@code full_name},
 * {@code roles}, {@code network_id}, {@code store_id}, {@code contractor_id}.
 *
 * <p>Выдача и валидация {@code exp}/{@code nbf} используют один источник времени —
 * {@link ClockPort} (в проде — systemUTC). Системные часы JVM декодером не используются:
 * иначе тесты с FixedClock и прод расходились бы во времени.
 */
public class JwtTokenAdapter implements TokenPort {

    private static final String CLAIM_USERNAME = "preferred_username";
    private static final String CLAIM_FULL_NAME = "full_name";
    private static final String CLAIM_ROLES = "roles";
    private static final String CLAIM_NETWORK_ID = "network_id";
    private static final String CLAIM_STORE_ID = "store_id";
    private static final String CLAIM_CONTRACTOR_ID = "contractor_id";

    /** Допустимое расхождение часов для exp/nbf — как дефолтный валидатор Nimbus. */
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

    private final JwtProperties properties;
    private final ClockPort clock;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public JwtTokenAdapter(JwtProperties properties, ClockPort clock) {
        this.properties = properties;
        this.clock = clock;
        SecretKey secretKey = secretKey(properties.secret());
        this.encoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
        NimbusJwtDecoder nimbusDecoder = NimbusJwtDecoder.withSecretKey(secretKey).build();
        // exp/nbf валидируются по ClockPort (единые часы с выдачей), а не по системным часам JVM.
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(CLOCK_SKEW);
        timestampValidator.setClock(new PortClock(clock));
        nimbusDecoder.setJwtValidator(timestampValidator);
        this.decoder = nimbusDecoder;
    }

    /** Exposes the signature-validating decoder for the resource-server configuration. */
    public JwtDecoder decoder() {
        return decoder;
    }

    @Override
    public String issue(CurrentUser user) {
        Instant now = clock.now();
        Instant expiresAt = now.plus(properties.accessTokenTtlMinutes(), ChronoUnit.MINUTES);

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.userId().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_USERNAME, user.username())
                .claim(CLAIM_FULL_NAME, user.fullName())
                .claim(CLAIM_ROLES, user.roleNames());
        if (user.networkId() != null) {
            claims.claim(CLAIM_NETWORK_ID, user.networkId().toString());
        }
        if (user.storeId() != null) {
            claims.claim(CLAIM_STORE_ID, user.storeId().toString());
        }
        if (user.contractorId() != null) {
            claims.claim(CLAIM_CONTRACTOR_ID, user.contractorId().toString());
        }

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    @Override
    public CurrentUser decode(String token) {
        Jwt jwt;
        try {
            jwt = decoder.decode(token);
        } catch (JwtValidationException ex) {
            throw new InvalidTokenException("Токен недействителен или истёк");
        } catch (JwtException | IllegalArgumentException ex) {
            throw new InvalidTokenException("Токен повреждён или некорректен");
        }

        if (!properties.issuer().equals(jwt.getIssuer().toString())) {
            throw new InvalidTokenException("Неверный издатель токена");
        }
        // Срок действия проверяется по ClockPort (детерминированно в тестах);
        // подпись дополнительно валидируется декодером.
        Instant tokenExpiry = jwt.getExpiresAt();
        if (tokenExpiry != null && !tokenExpiry.isAfter(clock.now())) {
            throw new InvalidTokenException("Токен истёк");
        }

        return new CurrentUser(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString(CLAIM_USERNAME),
                jwt.getClaimAsString(CLAIM_FULL_NAME),
                readRoles(jwt),
                readUuidClaim(jwt, CLAIM_NETWORK_ID),
                readUuidClaim(jwt, CLAIM_STORE_ID),
                readUuidClaim(jwt, CLAIM_CONTRACTOR_ID));
    }

    private Set<Role> readRoles(Jwt jwt) {
        List<String> names = jwt.getClaimAsStringList(CLAIM_ROLES);
        if (names == null) {
            return Set.of();
        }
        return names.stream()
                .map(name -> {
                    try {
                        return Role.valueOf(name);
                    } catch (IllegalArgumentException ex) {
                        return null;
                    }
                })
                .filter(role -> role != null)
                .collect(Collectors.toSet());
    }

    private UUID readUuidClaim(Jwt jwt, String claim) {
        String value = jwt.getClaimAsString(claim);
        return value == null ? null : UUID.fromString(value);
    }

    /** java.time.Clock поверх ClockPort — Nimbus валидирует exp/nbf теми же часами, что выдают токены. */
    private static final class PortClock extends Clock {

        private final ClockPort port;

        PortClock(ClockPort port) {
            this.port = port;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return port.now();
        }
    }

    private static SecretKey secretKey(String base64Secret) {
        byte[] bytes;
        try {
            bytes = java.util.Base64.getDecoder().decode(base64Secret);
        } catch (IllegalArgumentException ex) {
            bytes = base64Secret.getBytes(StandardCharsets.UTF_8);
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT-секрет должен быть не короче 32 байт");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
