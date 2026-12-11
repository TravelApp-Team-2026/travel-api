package pl.travelapi.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import pl.travelapi.shared.security.AttemptRule;

class AuthLimitPropertiesTest {

	private static final AttemptRule RULE = new AttemptRule(5, Duration.ofMinutes(15), Duration.ofMinutes(15));

	@Test
	void shouldAcceptCompleteSettings() {
		assertThatCode(() -> new AuthLimitProperties(RULE, RULE, RULE, RULE, 10_000)).doesNotThrowAnyException();
	}

	@Test
	void shouldRejectAMissingRule() {
		assertThatThrownBy(() -> new AuthLimitProperties(null, RULE, RULE, RULE, 10_000))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("must be set");
		assertThatThrownBy(() -> new AuthLimitProperties(RULE, null, RULE, RULE, 10_000))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AuthLimitProperties(RULE, RULE, null, RULE, 10_000))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new AuthLimitProperties(RULE, RULE, RULE, null, 10_000))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("password-change-per-user");
	}

	@Test
	void shouldRejectANonPositiveKeyCap() {
		assertThatThrownBy(() -> new AuthLimitProperties(RULE, RULE, RULE, RULE, 0))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("max-tracked-keys");
	}
}
