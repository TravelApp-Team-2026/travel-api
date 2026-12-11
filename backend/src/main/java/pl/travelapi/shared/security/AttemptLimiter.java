package pl.travelapi.shared.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts attempts per key (for example an IP address) in memory. When a key reaches the limit of its
 * {@link AttemptRule}, it is blocked for the rule's block duration; attempts made during the block are not
 * counted and do not extend it.
 * <p>
 * Memory is bounded: expired keys are removed regularly, and when the map is still full, the key with the
 * oldest activity is dropped. Under heavy concurrency the counts and the size cap are approximate.
 */
public class AttemptLimiter {

	private final AttemptRule rule;
	private final int maxKeys;
	private final Clock clock;
	private final Map<String, Entry> entries = new ConcurrentHashMap<>();
	private volatile Instant nextCleanup;

	public AttemptLimiter(AttemptRule rule, int maxKeys, Clock clock) {
		if (maxKeys <= 0) {
			throw new IllegalArgumentException("maxKeys must be positive.");
		}
		this.rule = rule;
		this.maxKeys = maxKeys;
		this.clock = clock;
		this.nextCleanup = clock.instant().plus(rule.window());
	}

	/** @return how long the key stays blocked, or {@link Duration#ZERO} when attempts are allowed */
	public Duration retryAfter(String key) {
		Entry entry = entries.get(key);
		if (entry == null) {
			return Duration.ZERO;
		}
		Instant now = clock.instant();
		Instant blockedUntil = entry.blockedUntil;
		if (blockedUntil == null || !blockedUntil.isAfter(now)) {
			return Duration.ZERO;
		}
		return Duration.between(now, blockedUntil);
	}

	/** Counts one attempt; the attempt that reaches the limit blocks the key. */
	public void recordAttempt(String key) {
		Instant now = clock.instant();
		makeRoomFor(key, now);
		entries.compute(key, (ignored, existing) -> {
			Entry entry = existing != null ? existing : new Entry();
			entry.record(now, rule);
			return entry;
		});
	}

	/** Forgets the key, so its next attempts are counted from zero. */
	public void reset(String key) {
		entries.remove(key);
	}

	int trackedKeys() {
		return entries.size();
	}

	private void makeRoomFor(String key, Instant now) {
		if (!now.isBefore(nextCleanup)) {
			removeExpired(now);
			nextCleanup = now.plus(rule.window());
		}
		if (entries.containsKey(key)) {
			return;
		}
		if (entries.size() >= maxKeys) {
			removeExpired(now);
		}
		if (entries.size() >= maxKeys) {
			evictLeastRecentlyActive();
		}
	}

	private void removeExpired(Instant now) {
		entries.values().removeIf(entry -> entry.isExpired(now, rule));
	}

	private void evictLeastRecentlyActive() {
		entries.entrySet().stream()
			.min(Comparator.comparing(entry -> entry.getValue().lastActivity))
			.ifPresent(entry -> entries.remove(entry.getKey()));
	}

	/** Changed only inside {@code ConcurrentHashMap.compute}, so one key is never updated by two threads at once. */
	private static final class Entry {

		private final ArrayDeque<Instant> attempts = new ArrayDeque<>();
		private volatile Instant blockedUntil;
		private volatile Instant lastActivity;

		void record(Instant now, AttemptRule rule) {
			if (isBlocked(now)) {
				return;
			}
			if (blockedUntil != null) {
				// the previous block has ended: start counting from zero
				blockedUntil = null;
				attempts.clear();
			}
			Instant windowStart = now.minus(rule.window());
			while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(windowStart)) {
				attempts.removeFirst();
			}
			attempts.addLast(now);
			lastActivity = now;
			if (attempts.size() >= rule.maxAttempts()) {
				blockedUntil = now.plus(rule.blockDuration());
			}
		}

		boolean isExpired(Instant now, AttemptRule rule) {
			if (isBlocked(now)) {
				return false;
			}
			return !lastActivity.plus(rule.window()).isAfter(now);
		}

		private boolean isBlocked(Instant now) {
			Instant until = blockedUntil;
			return until != null && until.isAfter(now);
		}
	}
}
