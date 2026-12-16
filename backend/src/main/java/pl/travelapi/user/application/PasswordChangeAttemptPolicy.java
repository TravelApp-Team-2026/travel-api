package pl.travelapi.user.application;

import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;
import pl.travelapi.auth.infrastructure.AuthLimitProperties;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AttemptLimiter;

/** Limits wrong current passwords when a logged-in user changes the password. */
@Component
public class PasswordChangeAttemptPolicy {

	private final AttemptLimiter wrongCurrentPasswords;

	public PasswordChangeAttemptPolicy(AuthLimitProperties properties, Clock clock) {
		this.wrongCurrentPasswords =
				new AttemptLimiter(properties.passwordChangePerUser(), properties.maxTrackedKeys(), clock);
	}

	/**
	 * @throws TooManyRequestsException if this user has used up the wrong attempts; the block also applies to the
	 *         correct password
	 */
	public void assertAllowed(long userId) {
		Duration retryAfter = wrongCurrentPasswords.retryAfter(key(userId));
		if (!retryAfter.isZero()) {
			throw new TooManyRequestsException(retryAfter);
		}
	}

	public void recordFailure(long userId) {
		wrongCurrentPasswords.recordAttempt(key(userId));
	}

	public void recordSuccess(long userId) {
		wrongCurrentPasswords.reset(key(userId));
	}

	private static String key(long userId) {
		return Long.toString(userId);
	}
}
