package pl.travelapi.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

	private static final Instant CREATED_AT = Instant.parse("2026-01-01T10:00:00Z");

	private static User newUser() {
		return User.create("anna@example.com", "old-hash", "Anna", CREATED_AT);
	}

	@Test
	void shouldHaveNoPasswordChangeTimeForANewUser() {
		assertThat(newUser().getPasswordChangedAt()).isNull();
	}

	@Test
	void shouldStoreTheNewHashAndTheChangeTimeInWholeSeconds() {
		User user = newUser();

		user.changePassword("new-hash", Instant.parse("2026-01-02T10:00:00.789Z"));

		assertThat(user.getPasswordHash()).isEqualTo("new-hash");
		assertThat(user.getPasswordChangedAt()).isEqualTo(Instant.parse("2026-01-02T10:00:00Z"));
	}
}
