package pl.travelapi.auth.application;

import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;
import pl.travelapi.auth.infrastructure.AuthLimitProperties;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AttemptLimiter;

/**
 * Attempt limits of login and registration. Unknown and existing e-mails are counted in exactly the same way,
 * so a lockout does not reveal whether an account exists.
 */
@Component
public class AuthAttemptPolicy {

	/** A longer address cannot exist; longer input is cut so that the counters stay small. */
	private static final int MAX_EMAIL_KEY_LENGTH = 254;

	private final AttemptLimiter loginPerAccount;
	private final AttemptLimiter loginPerIp;
	private final AttemptLimiter registrationPerIp;

	public AuthAttemptPolicy(AuthLimitProperties properties, Clock clock) {
		this.loginPerAccount = new AttemptLimiter(properties.loginPerAccount(), properties.maxTrackedKeys(), clock);
		this.loginPerIp = new AttemptLimiter(properties.loginPerIp(), properties.maxTrackedKeys(), clock);
		this.registrationPerIp = new AttemptLimiter(properties.registrationPerIp(), properties.maxTrackedKeys(), clock);
	}

	/**
	 * @param normalizedEmail the e-mail trimmed and lower-cased
	 * @throws TooManyRequestsException if this e-mail from this address, or the address itself, is blocked
	 */
	public void assertLoginAllowed(String normalizedEmail, String clientIp) {
		Duration accountWait = loginPerAccount.retryAfter(accountKey(normalizedEmail, clientIp));
		Duration ipWait = loginPerIp.retryAfter(clientIp);
		failIfBlocked(accountWait.compareTo(ipWait) >= 0 ? accountWait : ipWait);
	}

	public void recordLoginFailure(String normalizedEmail, String clientIp) {
		loginPerAccount.recordAttempt(accountKey(normalizedEmail, clientIp));
		loginPerIp.recordAttempt(clientIp);
	}

	/** Clears only the counter of this e-mail from this address; the counter of the address stays. */
	public void recordLoginSuccess(String normalizedEmail, String clientIp) {
		loginPerAccount.reset(accountKey(normalizedEmail, clientIp));
	}

	/**
	 * Counts a registration attempt (whatever its result).
	 *
	 * @throws TooManyRequestsException if the address has used up its registration attempts
	 */
	public void acquireRegistrationSlot(String clientIp) {
		failIfBlocked(registrationPerIp.retryAfter(clientIp));
		registrationPerIp.recordAttempt(clientIp);
	}

	private static void failIfBlocked(Duration retryAfter) {
		if (!retryAfter.isZero()) {
			throw new TooManyRequestsException(retryAfter);
		}
	}

	private static String accountKey(String normalizedEmail, String clientIp) {
		String email = normalizedEmail.length() > MAX_EMAIL_KEY_LENGTH
				? normalizedEmail.substring(0, MAX_EMAIL_KEY_LENGTH)
				: normalizedEmail;
		return email + "|" + clientIp;
	}
}
