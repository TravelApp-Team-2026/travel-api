package pl.travelapi.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class PasswordChangeTokenValidatorTest {

	private static final Instant CHANGED_AT = Instant.parse("2026-01-01T10:00:00Z");

	private static Jwt jwt(String subject, Instant issuedAt) {
		Jwt.Builder builder = Jwt.withTokenValue("token")
			.header("alg", "HS256")
			.subject(subject)
			.expiresAt(CHANGED_AT.plus(Duration.ofHours(1)));
		if (issuedAt != null) {
			builder.issuedAt(issuedAt);
		}
		return builder.build();
	}

	private static PasswordChangeTokenValidator validatorWithChangeAt(Instant changedAt) {
		return new PasswordChangeTokenValidator(userId -> Optional.ofNullable(changedAt));
	}

	@Test
	void shouldRejectATokenIssuedBeforeThePasswordChange() {
		var result = validatorWithChangeAt(CHANGED_AT).validate(jwt("42", CHANGED_AT.minusSeconds(1)));

		assertThat(result.hasErrors()).isTrue();
	}

	@Test
	void shouldAcceptATokenIssuedInTheSameSecondAsThePasswordChange() {
		var result = validatorWithChangeAt(CHANGED_AT).validate(jwt("42", CHANGED_AT));

		assertThat(result.hasErrors()).isFalse();
	}

	@Test
	void shouldAcceptATokenIssuedAfterThePasswordChange() {
		var result = validatorWithChangeAt(CHANGED_AT).validate(jwt("42", CHANGED_AT.plusSeconds(1)));

		assertThat(result.hasErrors()).isFalse();
	}

	@Test
	void shouldAcceptAnyTokenWhenThePasswordWasNeverChanged() {
		var result = validatorWithChangeAt(null).validate(jwt("42", CHANGED_AT.minus(Duration.ofDays(30))));

		assertThat(result.hasErrors()).isFalse();
	}

	@Test
	void shouldRejectATokenWithoutIssuedAt() {
		var result = validatorWithChangeAt(null).validate(jwt("42", null));

		assertThat(result.hasErrors()).isTrue();
	}

	@Test
	void shouldRejectASubjectThatIsNotANumberWithoutAskingTheLookup() {
		PasswordChangeTokenValidator validator = new PasswordChangeTokenValidator(userId -> {
			throw new AssertionError("The lookup must not be called for an invalid subject.");
		});

		var result = validator.validate(jwt("not-a-number", CHANGED_AT));

		assertThat(result.hasErrors()).isTrue();
	}

	@Test
	void shouldLookUpTheUserFromTheSubject() {
		AtomicLong askedFor = new AtomicLong();
		PasswordChangeTokenValidator validator = new PasswordChangeTokenValidator(userId -> {
			askedFor.set(userId);
			return Optional.empty();
		});

		validator.validate(jwt("42", CHANGED_AT));

		assertThat(askedFor).hasValue(42L);
	}
}
