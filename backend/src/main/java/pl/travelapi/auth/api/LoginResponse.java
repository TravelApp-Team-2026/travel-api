package pl.travelapi.auth.api;

import java.time.Instant;
import pl.travelapi.auth.application.AuthService.LoginResult;
import pl.travelapi.shared.security.AccessToken;
import pl.travelapi.user.domain.User;

/**
 * @param accessToken JWT to send as {@code Authorization: Bearer <accessToken>}
 * @param tokenType always {@code Bearer}
 * @param expiresAt when the token stops being valid; after that the user has to log in again
 * @param user the logged-in user, so the app does not need a separate request after login
 */
public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, UserSummary user) {

	public static LoginResponse from(LoginResult result) {
		return from(result.user(), result.token());
	}

	public static LoginResponse from(User user, AccessToken token) {
		return new LoginResponse(
				token.value(),
				"Bearer",
				token.expiresAt(),
				new UserSummary(user.getId(), user.getEmail(), user.getDisplayName()));
	}

	public record UserSummary(Long id, String email, String displayName) {
	}

	/** Keeps the token out of logs. */
	@Override
	public String toString() {
		return "LoginResponse[tokenType=" + tokenType + ", expiresAt=" + expiresAt + ", user=" + user + "]";
	}
}
