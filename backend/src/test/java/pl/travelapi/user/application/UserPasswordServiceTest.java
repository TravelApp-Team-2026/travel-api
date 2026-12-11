package pl.travelapi.user.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.travelapi.auth.infrastructure.AuthLimitProperties;
import pl.travelapi.shared.exception.InvalidRequestException;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AccessToken;
import pl.travelapi.shared.security.AttemptRule;
import pl.travelapi.shared.security.JwtTokenService;
import pl.travelapi.support.MutableClock;
import pl.travelapi.user.application.UserPasswordService.PasswordChangeResult;
import pl.travelapi.user.domain.User;
import pl.travelapi.user.infrastructure.UserRepository;

class UserPasswordServiceTest {

	private static final long USER_ID = 1L;
	private static final String CURRENT_PASSWORD = "current-password";
	private static final String NEW_PASSWORD = "brand-new-password";
	private static final String WRONG_PASSWORD = "wrong-password";
	private static final Duration FIFTEEN_MINUTES = Duration.ofMinutes(15);
	private static final AccessToken TOKEN = new AccessToken("new-token", Instant.parse("2026-01-02T10:00:00Z"));

	private final UserRepository userRepository = mock(UserRepository.class);
	private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
	private final JwtTokenService jwtTokenService = mock(JwtTokenService.class);
	private final MutableClock clock = new MutableClock();
	private final PasswordChangeAttemptPolicy attemptPolicy = new PasswordChangeAttemptPolicy(
			new AuthLimitProperties(rule(100), rule(100), rule(100), rule(2), 100), clock);
	private final UserPasswordService service =
			new UserPasswordService(userRepository, passwordEncoder, jwtTokenService, attemptPolicy, clock);
	private final User user =
			User.create("anna@example.com", passwordEncoder.encode(CURRENT_PASSWORD), "Anna", clock.instant());

	private static AttemptRule rule(int maxAttempts) {
		return new AttemptRule(maxAttempts, FIFTEEN_MINUTES, FIFTEEN_MINUTES);
	}

	@BeforeEach
	void stubCollaborators() {
		when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
		when(jwtTokenService.issue(USER_ID)).thenReturn(TOKEN);
	}

	private void assertWrongCurrentPasswordIsRejected() {
		assertThatThrownBy(() -> service.changePassword(USER_ID, WRONG_PASSWORD, NEW_PASSWORD))
			.isInstanceOfSatisfying(InvalidRequestException.class, ex -> {
				assertThat(ex.field()).isEqualTo("currentPassword");
				assertThat(ex.getMessage()).isEqualTo(UserPasswordService.WRONG_CURRENT_PASSWORD_MESSAGE);
			});
	}

	@Test
	void shouldChangeThePasswordAndIssueANewToken() {
		PasswordChangeResult result = service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD);

		assertThat(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash())).isTrue();
		assertThat(passwordEncoder.matches(CURRENT_PASSWORD, user.getPasswordHash())).isFalse();
		assertThat(result.token()).isEqualTo(TOKEN);
		assertThat(result.user()).isSameAs(user);
	}

	@Test
	void shouldStoreTheChangeTimeInWholeSeconds() {
		clock.advance(Duration.ofMillis(789));

		service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD);

		assertThat(user.getPasswordChangedAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
	}

	@Test
	void shouldRejectAWrongCurrentPasswordAndKeepThePassword() {
		String hashBefore = user.getPasswordHash();

		assertWrongCurrentPasswordIsRejected();

		assertThat(user.getPasswordHash()).isEqualTo(hashBefore);
		assertThat(user.getPasswordChangedAt()).isNull();
		verify(jwtTokenService, never()).issue(anyLong());
	}

	@Test
	void shouldRejectANewPasswordEqualToTheCurrentOne() {
		String hashBefore = user.getPasswordHash();

		assertThatThrownBy(() -> service.changePassword(USER_ID, CURRENT_PASSWORD, CURRENT_PASSWORD))
			.isInstanceOfSatisfying(InvalidRequestException.class, ex -> {
				assertThat(ex.field()).isEqualTo("newPassword");
				assertThat(ex.getMessage()).isEqualTo(UserPasswordService.SAME_PASSWORD_MESSAGE);
			});

		assertThat(user.getPasswordHash()).isEqualTo(hashBefore);
		verify(jwtTokenService, never()).issue(anyLong());
	}

	@Test
	void shouldTreatACurrentPasswordLongerThan72BytesAsWrongInsteadOfFailing() {
		// 37 characters, 74 bytes in UTF-8: BCrypt itself would throw
		String tooLong = "ą".repeat(37);

		assertThatThrownBy(() -> service.changePassword(USER_ID, tooLong, NEW_PASSWORD))
			.isInstanceOfSatisfying(InvalidRequestException.class,
					ex -> assertThat(ex.field()).isEqualTo("currentPassword"));
	}

	@Test
	void shouldThrowNotFoundWhenTheAccountNoLongerExists() {
		when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD))
			.isInstanceOf(ResourceNotFoundException.class)
			.hasMessage("Nie znaleziono użytkownika.");
	}

	@Test
	void shouldBlockTheChangeAfterTheWrongAttemptLimitEvenWithTheCorrectPassword() {
		assertWrongCurrentPasswordIsRejected();
		assertWrongCurrentPasswordIsRejected();

		assertThatThrownBy(() -> service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD))
			.isInstanceOf(TooManyRequestsException.class);

		verify(userRepository, times(2)).findById(USER_ID);
		assertThat(user.getPasswordChangedAt()).isNull();
	}

	@Test
	void shouldAllowTheChangeAgainWhenTheBlockEnds() {
		assertWrongCurrentPasswordIsRejected();
		assertWrongCurrentPasswordIsRejected();

		clock.advance(FIFTEEN_MINUTES.plusSeconds(1));

		service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD);
		assertThat(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash())).isTrue();
	}

	@Test
	void shouldClearTheWrongAttemptCounterAfterACorrectCurrentPassword() {
		assertWrongCurrentPasswordIsRejected();
		service.changePassword(USER_ID, CURRENT_PASSWORD, NEW_PASSWORD);

		// the counter starts from zero again: two more wrong attempts are still answered with 400, not 429
		assertWrongCurrentPasswordIsRejected();
		assertWrongCurrentPasswordIsRejected();
	}
}
