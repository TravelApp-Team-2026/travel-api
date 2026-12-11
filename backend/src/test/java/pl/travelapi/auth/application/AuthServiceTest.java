package pl.travelapi.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import pl.travelapi.auth.application.AuthService.LoginResult;
import pl.travelapi.shared.exception.ConflictException;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AccessToken;
import pl.travelapi.shared.security.JwtTokenService;
import pl.travelapi.user.domain.User;
import pl.travelapi.user.infrastructure.UserRepository;

class AuthServiceTest {

	private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
	private static final String CLIENT_IP = "203.0.113.5";
	private static final String EMAIL_TAKEN = "Nie udało się utworzyć konta. Jeśli masz już konto, zaloguj się.";

	private final UserRepository userRepository = mock(UserRepository.class);
	// low cost keeps the tests fast; spy to check that a hash comparison always happens
	private final PasswordEncoder passwordEncoder = spy(new BCryptPasswordEncoder(4));
	private final JwtTokenService jwtTokenService = mock(JwtTokenService.class);
	private final AuthAttemptPolicy attemptPolicy = mock(AuthAttemptPolicy.class);

	private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
	private final AuthService authService = new AuthService(userRepository, passwordEncoder, jwtTokenService,
			attemptPolicy, clock);

	@Test
	void shouldHashPasswordAndNormalizeEmailAndName() {
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User result = authService.register("  Anna@Example.COM ", "secret-password", "  Anna  ", CLIENT_IP);

		assertThat(result.getEmail()).isEqualTo("anna@example.com");
		assertThat(result.getDisplayName()).isEqualTo("Anna");
		assertThat(result.getPasswordHash()).isNotEqualTo("secret-password");
		assertThat(passwordEncoder.matches("secret-password", result.getPasswordHash())).isTrue();
		assertThat(result.getCreatedAt()).isEqualTo(NOW);
		assertThat(result.isPublicProfile()).isFalse();
	}

	@Test
	void shouldRejectEmailThatIsAlreadyRegisteredRegardlessOfCase() {
		when(userRepository.existsByEmail("anna@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register("Anna@Example.com", "secret-password", "Anna", CLIENT_IP))
			.isInstanceOf(ConflictException.class)
			.hasMessage(EMAIL_TAKEN);
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void shouldMapUniqueConstraintViolationToConflict() {
		when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

		assertThatThrownBy(() -> authService.register("anna@example.com", "secret-password", "Anna", CLIENT_IP))
			.isInstanceOf(ConflictException.class)
			.hasMessage(EMAIL_TAKEN);
	}

	@Test
	void shouldHashThePasswordBeforeCheckingWhetherTheEmailIsTaken() {
		when(userRepository.existsByEmail("anna@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register("anna@example.com", "secret-password", "Anna", CLIENT_IP))
			.isInstanceOf(ConflictException.class);

		InOrder order = inOrder(passwordEncoder, userRepository);
		order.verify(passwordEncoder).encode("secret-password");
		order.verify(userRepository).existsByEmail("anna@example.com");
	}

	@Test
	void shouldCountTheRegistrationAttemptBeforeAnyHashingOrDatabaseAccess() {
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		authService.register("anna@example.com", "secret-password", "Anna", CLIENT_IP);

		InOrder order = inOrder(attemptPolicy, passwordEncoder, userRepository);
		order.verify(attemptPolicy).acquireRegistrationSlot(CLIENT_IP);
		order.verify(passwordEncoder).encode("secret-password");
		order.verify(userRepository).existsByEmail("anna@example.com");
	}

	@Test
	void shouldRejectRegistrationWhenTheLimitIsReachedBeforeHashingOrTouchingTheDatabase() {
		doThrow(new TooManyRequestsException(Duration.ofHours(1))).when(attemptPolicy)
			.acquireRegistrationSlot(CLIENT_IP);

		assertThatThrownBy(() -> authService.register("anna@example.com", "secret-password", "Anna", CLIENT_IP))
			.isInstanceOf(TooManyRequestsException.class);

		verifyNoInteractions(userRepository);
		verify(passwordEncoder, never()).encode("secret-password");
	}

	private User existingUser(String email, String rawPassword) {
		User user = User.create(email, passwordEncoder.encode(rawPassword), "Anna", NOW);
		ReflectionTestUtils.setField(user, "id", 7L);
		when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
		return user;
	}

	@Test
	void shouldLogInWithCorrectCredentialsAndIssueTokenForUserId() {
		User user = existingUser("anna@example.com", "secret-password");
		AccessToken token = new AccessToken("jwt-value", NOW.plusSeconds(3600));
		when(jwtTokenService.issue(7L)).thenReturn(token);

		LoginResult result = authService.login("  Anna@Example.COM ", "secret-password", CLIENT_IP);

		assertThat(result.user()).isSameAs(user);
		assertThat(result.token()).isSameAs(token);
	}

	@Test
	void shouldGiveTheSameErrorForWrongPasswordAndUnknownEmail() {
		existingUser("anna@example.com", "secret-password");
		when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

		Throwable wrongPassword = catchThrowable(
				() -> authService.login("anna@example.com", "wrong-password", CLIENT_IP));
		Throwable unknownEmail = catchThrowable(
				() -> authService.login("nobody@example.com", "secret-password", CLIENT_IP));

		assertThat(wrongPassword).isInstanceOf(BadCredentialsException.class);
		assertThat(unknownEmail).isInstanceOf(BadCredentialsException.class);
		assertThat(unknownEmail).hasMessage(wrongPassword.getMessage());
		verify(jwtTokenService, never()).issue(anyLong());
	}

	@Test
	void shouldCompareAHashEvenForUnknownEmail() {
		when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> authService.login("nobody@example.com", "secret-password", CLIENT_IP))
			.isInstanceOf(BadCredentialsException.class);
		verify(passwordEncoder, times(1)).matches(eq("secret-password"),
				any(String.class));
	}

	@Test
	void shouldRejectPasswordLongerThanBcryptLimitAsBadCredentials() {
		existingUser("anna@example.com", "secret-password");

		assertThatThrownBy(() -> authService.login("anna@example.com", "ą".repeat(37), CLIENT_IP))
			.isInstanceOf(BadCredentialsException.class);
	}

	@Test
	void shouldCheckTheLoginLimitBeforeHashingOrTouchingTheDatabase() {
		doThrow(new TooManyRequestsException(Duration.ofMinutes(15))).when(attemptPolicy)
			.assertLoginAllowed("anna@example.com", CLIENT_IP);

		assertThatThrownBy(() -> authService.login("  Anna@Example.COM ", "secret-password", CLIENT_IP))
			.isInstanceOf(TooManyRequestsException.class);

		verifyNoInteractions(userRepository, jwtTokenService);
		verify(passwordEncoder, never()).matches(anyString(), anyString());
		verify(attemptPolicy, never()).recordLoginFailure(anyString(), anyString());
	}

	@Test
	void shouldRecordAFailureForWrongPasswordAndForUnknownEmail() {
		existingUser("anna@example.com", "secret-password");
		when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

		catchThrowable(() -> authService.login("anna@example.com", "wrong-password", CLIENT_IP));
		catchThrowable(() -> authService.login("nobody@example.com", "secret-password", CLIENT_IP));

		verify(attemptPolicy).recordLoginFailure("anna@example.com", CLIENT_IP);
		verify(attemptPolicy).recordLoginFailure("nobody@example.com", CLIENT_IP);
		verify(attemptPolicy, never()).recordLoginSuccess(anyString(), anyString());
	}

	@Test
	void shouldClearTheAccountCounterAfterASuccessfulLogin() {
		existingUser("anna@example.com", "secret-password");
		when(jwtTokenService.issue(7L)).thenReturn(new AccessToken("jwt-value", NOW.plusSeconds(3600)));

		authService.login("  Anna@Example.COM ", "secret-password", CLIENT_IP);

		verify(attemptPolicy).recordLoginSuccess("anna@example.com", CLIENT_IP);
		verify(attemptPolicy, never()).recordLoginFailure(anyString(), anyString());
	}
}
