package pl.travelapi.shared.exception;

import java.time.Duration;

/** Thrown when a client made too many attempts. Mapped to HTTP 429 with a {@code Retry-After} header. */
public class TooManyRequestsException extends RuntimeException {

	private static final long MILLIS_PER_SECOND = 1000;
	private static final long SECONDS_PER_MINUTE = 60;

	private final long retryAfterSeconds;

	/** @param retryAfter how long the client has to wait; rounded up to whole seconds, at least one */
	public TooManyRequestsException(Duration retryAfter) {
		super("Too many attempts");
		this.retryAfterSeconds = Math.max(1, (retryAfter.toMillis() + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND);
	}

	/** Value of the {@code Retry-After} header (an integer number of seconds). */
	public long retryAfterSeconds() {
		return retryAfterSeconds;
	}

	/** Whole minutes rounded up (at least one), for the message shown to the user. */
	public long retryAfterMinutes() {
		return (retryAfterSeconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE;
	}
}
