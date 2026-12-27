package note.taking.services;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import note.taking.auth.JwtProperties;
import note.taking.error.UsernameTakenException;
import note.taking.models.User;
import note.taking.models.UserRepository;
import note.taking.models.dto.LoginRequest;
import note.taking.models.dto.RegisterRequest;
import note.taking.models.dto.TokenResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final String SECRET = "unit-test-secret-that-is-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-12-27T17:00:00Z");

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private SecretKey key;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4); // low cost factor keeps tests fast
        key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");

        TokenService tokenService = new TokenService(
                new NimbusJwtEncoder(new ImmutableSecret<>(key)),
                new JwtProperties(SECRET, Duration.ofHours(1)),
                Clock.fixed(NOW, ZoneOffset.UTC));
        authService = new AuthService(userRepository, passwordEncoder, tokenService);
    }

    @Test
    void registerStoresBcryptHashNotPlainPassword() {
        authService.register(new RegisterRequest("karen", "correct-horse"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("karen");
        assertThat(saved.getValue().getPasswordHash())
                .isNotEqualTo("correct-horse")
                .startsWith("$2");
        assertThat(passwordEncoder.matches("correct-horse", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void registerWithExistingUsernameThrows() {
        when(userRepository.existsByUsername("karen")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("karen", "correct-horse")))
                .isInstanceOf(UsernameTakenException.class);
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void registerRaceOnUniqueConstraintThrowsUsernameTaken() {
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> authService.register(new RegisterRequest("karen", "correct-horse")))
                .isInstanceOf(UsernameTakenException.class);
    }

    @Test
    void loginReturnsTokenForUsernameExpiringInOneHour() {
        givenUser("karen", "correct-horse");

        TokenResponse response = authService.login(new LoginRequest("karen", "correct-horse"));

        assertThat(response.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(jwt -> org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success());
        Jwt jwt = decoder.decode(response.token());
        assertThat(jwt.getSubject()).isEqualTo("karen");
        assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
    }

    @Test
    void loginWithWrongPasswordFails() {
        givenUser("karen", "correct-horse");

        assertThatThrownBy(() -> authService.login(new LoginRequest("karen", "wrong-password")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Wrong username or password");
    }

    @Test
    void loginWithUnknownUsernameFailsWithSameMessage() {
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody", "correct-horse")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Wrong username or password");
    }

    private void givenUser(String username, String password) {
        User user = new User(username, passwordEncoder.encode(password));
        when(userRepository.findByUsername(username)).thenReturn(Optional.of(user));
    }
}
