package pl.travelapi.user.infrastructure;

import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pl.travelapi.shared.security.PasswordChangeLookup;

/** Reads the time of the last password change from the database (one primary-key lookup per call). */
@Component
class UserPasswordChangeLookup implements PasswordChangeLookup {

	private final UserRepository userRepository;

	UserPasswordChangeLookup(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@Override
	public Optional<Instant> passwordChangedAt(long userId) {
		return userRepository.findPasswordChangedAtById(userId);
	}
}
