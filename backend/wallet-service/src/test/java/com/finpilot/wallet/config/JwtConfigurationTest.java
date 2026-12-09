package com.finpilot.wallet.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtConfigurationTest {

    private static final SecretKey KEY = new SecretKeySpec(
            "wallet-test-secret-that-is-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private static final JwtEncoder ENCODER = new NimbusJwtEncoder(new ImmutableSecret<>(KEY));

    @Test
    void acceptsValidIdentityIssuerAndRejectsWrongIssuer() {
        JwtConfiguration configuration = new JwtConfiguration();
        JwtDecoder decoder = configuration.jwtDecoder(KEY, "finpilot-identity");

        assertThat(decoder.decode(token("finpilot-identity", Instant.now().plusSeconds(60))).getSubject())
                .isEqualTo("10000000-0000-4000-8000-000000000001");
        assertThatThrownBy(() -> decoder.decode(token("another-issuer", Instant.now().plusSeconds(60))))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredTokenEvenWhenSignatureAndIssuerAreValid() {
        JwtDecoder decoder = new JwtConfiguration().jwtDecoder(KEY, "finpilot-identity");

        assertThatThrownBy(() -> decoder.decode(token("finpilot-identity", Instant.now().minusSeconds(60))))
                .isInstanceOf(JwtException.class);
    }

    private static String token(String issuer, Instant expiresAt) {
        Instant issuedAt = Instant.now().minusSeconds(120);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("10000000-0000-4000-8000-000000000001")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("email", "alex@example.test")
                .build();
        return ENCODER.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
