package pl.travelapi.user.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.travelapi.shared.exception.InvalidRequestException;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.shared.exception.TooManyRequestsException;
import pl.travelapi.shared.security.AccessToken;
import pl.travelapi.shared.security.JwtTokenService;
import pl.travelapi.user.domain.User;
import pl.travelapi.user.infrastructure.UserRepository;

@Service
public class UserPasswordService {

	static final String WRONG_CURRENT_PASSWORD_MESSAGE = "Obecne hasło jest nieprawidłowe.";
	static final String SAME_PASSWORD_MESSAGE = "Nowe hasło musi się różnić od obecnego.";

	/** BCrypt compares at most 72 bytes; no account can have a longer password (see RegisterRequest). */
	private static final int MAX_PASSWORD_BYTES = 72;

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwtTokenService;
	private final PasswordChangeAttemptPolicy attemptPolicy;
	private final Clock clock;

	public UserPasswordService(UserRepository userRepository, PasswordEncoder passwordEncoder,
			JwtTokenService jwtTokenService, PasswordChangeAttemptPolicy attemptPolicy, Clock clock) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtTokenService = jwtTokenService;
		this.attemptPolicy = attemptPolicy;
		this.clock = clock;
	}

	/**
	 * Replaces the password and issues a new token. Every token issued before this moment stops working (see
	 * {@code PasswordChangeTokenValidator}). The attempt limit is checked first, before any database access or
	 * hashing; a wrong current password is counted, a correct one clears the counter.
	 *
	 * @throws TooManyRequestsException if the user has used up the wrong attempts
	 * @throws ResourceNotFoundException if the account no longer exists
	 * @throws InvalidRequestException if the current password is wrong ({@code currentPassword}) or the new one
	 *         equals it ({@code newPassword})
	 */
	@Transactional
	public PasswordChangeResult changePassword(long userId, String currentPassword, String newPassword) {
		attemptPolicy.assertAllowed(userId);
		User user = userRepository.findById(userId)
			.orElseThrow(() -> new ResourceNotFoundException(UserProfileService.USER_NOT_FOUND_MESSAGE));
		if (!matches(currentPassword, user.getPasswordHash())) {
			attemptPolicy.recordFailure(userId);
			throw new InvalidRequestException("currentPassword", WRONG_CURRENT_PASSWORD_MESSAGE);
		}
		attemptPolicy.recordSuccess(userId);
		if (newPassword.equals(currentPassword)) {
			throw new InvalidRequestException("newPassword", SAME_PASSWORD_MESSAGE);
		}
		Instant changedAt = Instant.now(clock);
		user.changePassword(passwordEncoder.encode(newPassword), changedAt);
		return new PasswordChangeResult(user, jwtTokenService.issue(userId));
	}

	private boolean matches(String rawPassword, String passwordHash) {
		if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			// BCrypt would reject it, and no account has such a password
			return false;
		}
		return passwordEncoder.matches(rawPassword, passwordHash);
	}

	public record PasswordChangeResult(User user, AccessToken token) {
	}
}
