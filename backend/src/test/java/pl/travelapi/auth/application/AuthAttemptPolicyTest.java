package pl.travelapi.auth.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import pl.travelapi.auth.infrastructure.AuthLimitProperties;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AttemptRule;
import pl.travelapi.support.MutableClock;

class AuthAttemptPolicyTest {

	private static final String IP = "10.0.0.1";
	private static final String OTHER_IP = "10.0.0.2";
	private static final String EMAIL = "anna@example.com";
	private static final Duration FIFTEEN_MINUTES = Duration.ofMinutes(15);

	private final MutableClock clock = new MutableClock();
	private final AuthAttemptPolicy policy = new AuthAttemptPolicy(
			new AuthLimitProperties(rule(3), rule(5), rule(2), rule(4), 100), clock);

	private static AttemptRule rule(int maxAttempts) {
		return new AttemptRule(maxAttempts, FIFTEEN_MINUTES, FIFTEEN_MINUTES);
	}

	private void failLogins(String email, String ip, int times) {
		for (int i = 0; i < times; i++) {
			policy.recordLoginFailure(email, ip);
		}
	}

	@Test
	void shouldBlockAnEmailFromOneAddressAfterTheAccountLimit() {
		failLogins(EMAIL, IP, 3);

		assertThatThrownBy(() -> policy.assertLoginAllowed(EMAIL, IP)).isInstanceOf(TooManyRequestsException.class);
	}

	@Test
	void shouldNotBlockOtherEmailsOrOtherAddressesAfterTheAccountLimit() {
		failLogins(EMAIL, IP, 3);

		assertThatCode(() -> policy.assertLoginAllowed("bob@example.com", IP)).doesNotThrowAnyException();
		assertThatCode(() -> policy.assertLoginAllowed(EMAIL, OTHER_IP)).doesNotThrowAnyException();
	}

	@Test
	void shouldBlockAnAddressAfterFailuresForDifferentEmails() {
		for (int i = 0; i < 5; i++) {
			policy.recordLoginFailure("user" + i + "@example.com", IP);
		}

		assertThatThrownBy(() -> policy.assertLoginAllowed("new@example.com", IP))
			.isInstanceOf(TooManyRequestsException.class);
		assertThatCode(() -> policy.assertLoginAllowed("new@example.com", OTHER_IP)).doesNotThrowAnyException();
	}

	@Test
	void shouldClearTheAccountCounterAfterASuccessfulLogin() {
		failLogins(EMAIL, IP, 2);

		policy.recordLoginSuccess(EMAIL, IP);
		failLogins(EMAIL, IP, 2);

		assertThatCode(() -> policy.assertLoginAllowed(EMAIL, IP)).doesNotThrowAnyException();
	}

	@Test
	void shouldKeepTheAddressCounterAfterASuccessfulLogin() {
		failLogins(EMAIL, IP, 2);
		policy.recordLoginSuccess(EMAIL, IP);
		failLogins(EMAIL, IP, 2);

		policy.recordLoginFailure("other@example.com", IP);

		assertThatThrownBy(() -> policy.assertLoginAllowed("third@example.com", IP))
			.isInstanceOf(TooManyRequestsException.class);
	}

	@Test
	void shouldAllowLoginAgainWhenTheBlockEnds() {
		failLogins(EMAIL, IP, 3);

		clock.advance(FIFTEEN_MINUTES.plusSeconds(1));

		assertThatCode(() -> policy.assertLoginAllowed(EMAIL, IP)).doesNotThrowAnyException();
	}

	@Test
	void shouldCountLongEmailsThatDifferOnlyAtTheEndAsOne() {
		String prefix = "a".repeat(254);

		policy.recordLoginFailure(prefix + "1", IP);
		policy.recordLoginFailure(prefix + "2", IP);
		policy.recordLoginFailure(prefix + "3", IP);

		assertThatThrownBy(() -> policy.assertLoginAllowed(prefix + "4", IP))
			.isInstanceOf(TooManyRequestsException.class);
	}

	@Test
	void shouldBlockTheThirdRegistrationFromOneAddress() {
		policy.acquireRegistrationSlot(IP);
		policy.acquireRegistrationSlot(IP);

		assertThatThrownBy(() -> policy.acquireRegistrationSlot(IP)).isInstanceOf(TooManyRequestsException.class);
		assertThatCode(() -> policy.acquireRegistrationSlot(OTHER_IP)).doesNotThrowAnyException();
	}

	@Test
	void shouldAllowRegistrationAgainWhenTheBlockEnds() {
		policy.acquireRegistrationSlot(IP);
		policy.acquireRegistrationSlot(IP);
		clock.advance(FIFTEEN_MINUTES.plusSeconds(1));

		assertThatCode(() -> policy.acquireRegistrationSlot(IP)).doesNotThrowAnyException();
	}
}
