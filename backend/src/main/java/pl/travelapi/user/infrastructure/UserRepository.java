package pl.travelapi.user.infrastructure;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.travelapi.user.domain.User;

public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);

	/** Empty when the user does not exist or never changed the password. */
	@Query("select u.passwordChangedAt from User u where u.id = :userId")
	Optional<Instant> findPasswordChangedAtById(@Param("userId") long userId);
}
