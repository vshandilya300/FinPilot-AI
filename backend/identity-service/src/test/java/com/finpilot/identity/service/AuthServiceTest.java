package com.finpilot.identity.service;

import com.finpilot.identity.dto.LoginRequest;
import com.finpilot.identity.dto.RegisterRequest;
import com.finpilot.identity.entity.UserAccount;
import com.finpilot.identity.repository.UserAccountRepository;
import com.finpilot.identity.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserAccountRepository users;

    @Mock
    private JwtService jwtService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    @Test
    void registersNormalizedEmailWithBcryptHash() {
        when(users.existsByEmail("alex@example.test")).thenReturn(false);
        when(users.saveAndFlush(any(UserAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
        AuthService service = new AuthService(users, passwordEncoder, jwtService);

        var response = service.register(new RegisterRequest(" Alex@Example.Test ", " Alex Demo ", "FinPilotTestPass1!"));

        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).saveAndFlush(captor.capture());
        UserAccount saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("alex@example.test");
        assertThat(saved.getFullName()).isEqualTo("Alex Demo");
        assertThat(saved.getPasswordHash()).isNotEqualTo("FinPilotTestPass1!");
        assertThat(passwordEncoder.matches("FinPilotTestPass1!", saved.getPasswordHash())).isTrue();
        assertThat(response.email()).isEqualTo(saved.getEmail());
    }

    @Test
    void rejectsDuplicateEmailWithConflict() {
        when(users.existsByEmail("alex@example.test")).thenReturn(true);
        AuthService service = new AuthService(users, passwordEncoder, jwtService);

        assertThatThrownBy(() -> service.register(new RegisterRequest("alex@example.test", "Alex Demo", "FinPilotTestPass1!")))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void handlesConcurrentDuplicateEmailWithConflict() {
        when(users.existsByEmail("alex@example.test")).thenReturn(false);
        when(users.saveAndFlush(any(UserAccount.class))).thenThrow(new DataIntegrityViolationException("unique email"));
        AuthService service = new AuthService(users, passwordEncoder, jwtService);

        assertThatThrownBy(() -> service.register(new RegisterRequest("alex@example.test", "Alex Demo", "FinPilotTestPass1!")))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void issuesTokenOnlyForActiveUserWithMatchingPassword() {
        String hash = passwordEncoder.encode("FinPilotTestPass1!");
        UserAccount user = new UserAccount(UUID.randomUUID(), "alex@example.test", "Alex Demo", hash, "ACTIVE", Instant.now());
        when(users.findByEmail("alex@example.test")).thenReturn(Optional.of(user));
        when(jwtService.issue(user)).thenReturn("signed.jwt.token");
        when(jwtService.lifetimeSeconds()).thenReturn(900L);
        AuthService service = new AuthService(users, passwordEncoder, jwtService);

        var response = service.login(new LoginRequest("Alex@Example.Test", "FinPilotTestPass1!"));

        assertThat(response.accessToken()).isEqualTo("signed.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(900L);
    }

    @Test
    void rejectsInvalidCredentialsWithoutRevealingWhichFieldFailed() {
        when(users.findByEmail("alex@example.test")).thenReturn(Optional.empty());
        AuthService service = new AuthService(users, passwordEncoder, jwtService);

        assertThatThrownBy(() -> service.login(new LoginRequest("alex@example.test", "wrongpassword")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Invalid email or password");
    }
}
