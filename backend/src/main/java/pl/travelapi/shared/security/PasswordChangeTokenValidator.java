package pl.travelapi.shared.security;

import java.time.Instant;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Rejects a token issued before the last password change of its user, so changing the password ends every older
 * session. A token issued in the same second as the change is accepted ({@code iat} has second precision).
 * A token without {@code iat} or with a user id that is not a number is rejected: its age is unknown.
 */
public class PasswordChangeTokenValidator implements OAuth2TokenValidator<Jwt> {

	private static final OAuth2TokenValidatorResult REJECTED = OAuth2TokenValidatorResult.failure(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "The token is no longer valid.", null));

	private final PasswordChangeLookup passwordChanges;

	public PasswordChangeTokenValidator(PasswordChangeLookup passwordChanges) {
		this.passwordChanges = passwordChanges;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		Instant issuedAt = jwt.getIssuedAt();
		Long userId = parseUserId(jwt.getSubject());
		if (issuedAt == null || userId == null) {
			return REJECTED;
		}
		boolean issuedBeforeChange = passwordChanges.passwordChangedAt(userId)
			.map(issuedAt::isBefore)
			.orElse(false);
		return issuedBeforeChange ? REJECTED : OAuth2TokenValidatorResult.success();
	}

	private static Long parseUserId(String subject) {
		if (subject == null) {
			return null;
		}
		try {
			return Long.parseLong(subject);
		}
		catch (NumberFormatException e) {
			return null;
		}
	}
}
