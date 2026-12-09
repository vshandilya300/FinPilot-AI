package com.finpilot.identity.security;

import com.finpilot.identity.entity.UserAccount;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final SecretKey KEY = new SecretKeySpec(
            "test-secret-key-that-is-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private static final JwtEncoder ENCODER = new NimbusJwtEncoder(new ImmutableSecret<>(KEY));
    private static final JwtDecoder DECODER = NimbusJwtDecoder.withSecretKey(KEY)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();

    @Test
    void issuesSignedTokenWithUserSubjectIssuerAndExpiry() {
        JwtService service = new JwtService(ENCODER, "finpilot-identity", Duration.ofMinutes(15));
        UserAccount user = new UserAccount(UUID.randomUUID(), "alex@example.test", "Alex Demo", "hash", "ACTIVE", Instant.now());

        String token = service.issue(user);
        var decoded = DECODER.decode(token);

        assertThat(decoded.getSubject()).isEqualTo(user.getId().toString());
        assertThat(decoded.getClaimAsString("email")).isEqualTo(user.getEmail());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("finpilot-identity");
        assertThat(decoded.getExpiresAt()).isAfter(Instant.now());
        assertThat(service.lifetimeSeconds()).isEqualTo(900L);
    }

    @Test
    void rejectsTokenWithInvalidSignature() {
        JwtService service = new JwtService(ENCODER, "finpilot-identity", Duration.ofMinutes(15));
        UserAccount user = new UserAccount(UUID.randomUUID(), "alex@example.test", "Alex Demo", "hash", "ACTIVE", Instant.now());
        String token = service.issue(user);
        String[] segments = token.split("\\.");
        byte[] signature = Base64.getUrlDecoder().decode(segments[2]);
        signature[0] ^= 0x01;
        String tampered = segments[0] + "." + segments[1] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);

        assertThatThrownBy(() -> DECODER.decode(tampered)).isInstanceOf(RuntimeException.class);
    }
}
