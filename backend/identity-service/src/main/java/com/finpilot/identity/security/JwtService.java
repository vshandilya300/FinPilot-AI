package com.finpilot.identity.security;

import com.finpilot.identity.entity.UserAccount;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
public class JwtService {

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration tokenLifetime;

    public JwtService(JwtEncoder encoder,
                      @org.springframework.beans.factory.annotation.Value("${app.jwt.issuer}") String issuer,
                      @org.springframework.beans.factory.annotation.Value("${app.jwt.lifetime}") Duration tokenLifetime) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.tokenLifetime = tokenLifetime;
    }

    public String issue(UserAccount user) {
        Instant issuedAt = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(tokenLifetime))
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long lifetimeSeconds() {
        return tokenLifetime.toSeconds();
    }
}
