package pl.travelapi.shared.security;

import java.time.Duration;

/**
 * One attempt-limiting rule.
 *
 * @param maxAttempts how many attempts inside {@code window} are allowed; the attempt that reaches this number
 *        starts the block
 * @param window how long an attempt is counted
 * @param blockDuration how long every further attempt is rejected once the limit is reached
 */
public record AttemptRule(int maxAttempts, Duration window, Duration blockDuration) {

	public AttemptRule {
		if (maxAttempts <= 0) {
			throw new IllegalStateException("The attempt limit must be positive.");
		}
		if (window == null || window.isZero() || window.isNegative()) {
			throw new IllegalStateException("The attempt window must be positive.");
		}
		if (blockDuration == null || blockDuration.isZero() || blockDuration.isNegative()) {
			throw new IllegalStateException("The block duration must be positive.");
		}
	}
}
