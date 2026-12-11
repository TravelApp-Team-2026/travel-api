package pl.travelapi.shared.security;

import java.time.Instant;
import java.util.Optional;

/** Tells when a user last changed the password; used to reject tokens issued before that moment. */
@FunctionalInterface
public interface PasswordChangeLookup {

	/** @return the time of the last password change, or empty if the user never changed it or does not exist */
	Optional<Instant> passwordChangedAt(long userId);
}
