package pl.travelapi.shared.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AttemptRuleTest {

	private static final Duration MINUTE = Duration.ofMinutes(1);

	@Test
	void shouldAcceptPositiveValues() {
		assertThatCode(() -> new AttemptRule(5, Duration.ofMinutes(15), Duration.ofMinutes(15)))
			.doesNotThrowAnyException();
	}

	@Test
	void shouldRejectZeroOrNegativeAttemptLimit() {
		assertThatThrownBy(() -> new AttemptRule(0, MINUTE, MINUTE))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("attempt limit");
		assertThatThrownBy(() -> new AttemptRule(-1, MINUTE, MINUTE))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void shouldRejectMissingZeroOrNegativeWindow() {
		assertThatThrownBy(() -> new AttemptRule(5, null, MINUTE))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("window");
		assertThatThrownBy(() -> new AttemptRule(5, Duration.ZERO, MINUTE))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AttemptRule(5, MINUTE.negated(), MINUTE))
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void shouldRejectMissingZeroOrNegativeBlockDuration() {
		assertThatThrownBy(() -> new AttemptRule(5, MINUTE, null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("block duration");
		assertThatThrownBy(() -> new AttemptRule(5, MINUTE, Duration.ZERO))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AttemptRule(5, MINUTE, MINUTE.negated()))
			.isInstanceOf(IllegalStateException.class);
	}
}
