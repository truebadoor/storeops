package ru.storeops.core.identity.infrastructure.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import ru.storeops.core.identity.application.TokenPort;
import ru.storeops.core.shared.application.port.CurrentUser;

/** Restores the authenticated {@link CurrentUser} principal from a validated JWT. */
public class JwtToCurrentUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final TokenPort tokenPort;

    public JwtToCurrentUserConverter(TokenPort tokenPort) {
        this.tokenPort = tokenPort;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        CurrentUser user = tokenPort.decode(jwt.getTokenValue());
        var authorities = user.roles().stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();
        return new UsernamePasswordAuthenticationToken(user, null, authorities);
    }
}
