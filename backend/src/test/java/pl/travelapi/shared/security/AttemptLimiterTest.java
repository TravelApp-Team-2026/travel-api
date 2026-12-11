package pl.travelapi.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import pl.travelapi.support.MutableClock;

class AttemptLimiterTest {

	private static final Duration WINDOW = Duration.ofMinutes(10);
	private static final String KEY = "10.0.0.1";

	private final MutableClock clock = new MutableClock();

	private AttemptLimiter limiter(int maxAttempts, int maxKeys) {
		return new AttemptLimiter(new AttemptRule(maxAttempts, WINDOW, WINDOW), maxKeys, clock);
	}

	private static void record(AttemptLimiter limiter, String key, int times) {
		for (int i = 0; i < times; i++) {
			limiter.recordAttempt(key);
		}
	}

	@Test
	void shouldAllowAttemptsBelowTheLimit() {
		AttemptLimiter limiter = limiter(3, 100);

		record(limiter, KEY, 2);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldBlockForTheWholeBlockDurationWhenTheLimitIsReached() {
		AttemptLimiter limiter = limiter(3, 100);

		record(limiter, KEY, 3);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(WINDOW);
	}

	@Test
	void shouldCountDownAndAllowAgainWhenTheBlockEnds() {
		AttemptLimiter limiter = limiter(3, 100);
		record(limiter, KEY, 3);

		clock.advance(Duration.ofMinutes(4));
		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ofMinutes(6));

		clock.advance(Duration.ofMinutes(6));
		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldNotBlockOtherKeys() {
		AttemptLimiter limiter = limiter(3, 100);

		record(limiter, KEY, 3);

		assertThat(limiter.retryAfter("10.0.0.2")).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldNotExtendTheBlockWhenMoreAttemptsAreRecorded() {
		AttemptLimiter limiter = limiter(3, 100);
		record(limiter, KEY, 3);
		clock.advance(Duration.ofMinutes(5));

		limiter.recordAttempt(KEY);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ofMinutes(5));
	}

	@Test
	void shouldStartCountingFromZeroAfterTheBlockEnds() {
		AttemptLimiter limiter = limiter(3, 100);
		record(limiter, KEY, 3);
		clock.advance(WINDOW.plusSeconds(1));

		record(limiter, KEY, 2);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldForgetAttemptsOlderThanTheWindow() {
		AttemptLimiter limiter = limiter(3, 100);
		record(limiter, KEY, 2);
		clock.advance(WINDOW.plusSeconds(1));

		limiter.recordAttempt(KEY);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldStartCountingFromZeroAfterReset() {
		AttemptLimiter limiter = limiter(3, 100);
		record(limiter, KEY, 2);

		limiter.reset(KEY);
		record(limiter, KEY, 2);

		assertThat(limiter.retryAfter(KEY)).isEqualTo(Duration.ZERO);
	}

	@Test
	void shouldRemoveExpiredKeys() {
		AttemptLimiter limiter = limiter(3, 100);
		limiter.recordAttempt("a");
		limiter.recordAttempt("b");
		clock.advance(WINDOW.plusSeconds(1));

		limiter.recordAttempt("c");

		assertThat(limiter.trackedKeys()).isEqualTo(1);
	}

	@Test
	void shouldKeepBlockedKeysWhenCleaningUp() {
		// the block lasts longer than the window, so the regular cleanup runs while the key is still blocked
		AttemptLimiter limiter = new AttemptLimiter(new AttemptRule(1, WINDOW, WINDOW.multipliedBy(2)), 100, clock);
		limiter.recordAttempt("blocked");
		clock.advance(WINDOW.plusSeconds(1));

		limiter.recordAttempt("other");

		assertThat(limiter.trackedKeys()).isEqualTo(2);
		assertThat(limiter.retryAfter("blocked")).isEqualTo(WINDOW.minusSeconds(1));
	}

	@Test
	void shouldNotTrackMoreKeysThanTheCapAndDropTheOldestActivity() {
		AttemptLimiter limiter = limiter(1, 2);
		limiter.recordAttempt("a");
		clock.advance(Duration.ofSeconds(1));
		limiter.recordAttempt("b");
		clock.advance(Duration.ofSeconds(1));

		limiter.recordAttempt("c");

		assertThat(limiter.trackedKeys()).isEqualTo(2);
		assertThat(limiter.retryAfter("a")).isEqualTo(Duration.ZERO);
		assertThat(limiter.retryAfter("b")).isPositive();
		assertThat(limiter.retryAfter("c")).isPositive();
	}

	@Test
	void shouldNotDropAKnownKeyWhenTheCapIsReached() {
		AttemptLimiter limiter = limiter(2, 1);
		limiter.recordAttempt(KEY);

		limiter.recordAttempt(KEY);

		assertThat(limiter.trackedKeys()).isEqualTo(1);
		assertThat(limiter.retryAfter(KEY)).isEqualTo(WINDOW);
	}
}
