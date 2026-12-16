package pl.travelapi.user.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.user.domain.User;

@IntegrationTest
class UserRepositoryIntegrationTest {

	private static final String EMAIL = "anna@example.com";
	private static final Instant CREATED_AT = Instant.parse("2026-01-01T10:00:00Z");

	private final UserRepository userRepository;

	@Autowired
	UserRepositoryIntegrationTest(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@AfterEach
	void cleanUp() {
		userRepository.deleteAll();
	}

	@Test
	void shouldSaveUserAndFindItByEmail() {
		userRepository.saveAndFlush(User.create(EMAIL, "hash", "Anna", CREATED_AT));

		Optional<User> found = userRepository.findByEmail(EMAIL);

		assertThat(found).isPresent();
		assertThat(found.get().getId()).isNotNull();
		assertThat(found.get().getDisplayName()).isEqualTo("Anna");
		assertThat(found.get().getPasswordHash()).isEqualTo("hash");
		assertThat(found.get().getCreatedAt()).isEqualTo(CREATED_AT);
	}

	@Test
	void shouldCreateUserWithPrivateProfileAndNoBioByDefault() {
		userRepository.saveAndFlush(User.create(EMAIL, "hash", "Anna", CREATED_AT));

		User found = userRepository.findByEmail(EMAIL).orElseThrow();

		assertThat(found.isPublicProfile()).isFalse();
		assertThat(found.getBio()).isNull();
	}

	@Test
	void shouldReturnEmptyWhenEmailDoesNotExist() {
		assertThat(userRepository.findByEmail("missing@example.com")).isEmpty();
	}

	@Test
	void shouldRejectDuplicateEmail() {
		userRepository.saveAndFlush(User.create(EMAIL, "hash", "Anna", CREATED_AT));

		assertThatThrownBy(() -> userRepository.saveAndFlush(User.create(EMAIL, "other", "Ania", CREATED_AT)))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void shouldReturnThePasswordChangeTimeOnlyAfterThePasswordWasChanged() {
		User saved = userRepository.saveAndFlush(User.create(EMAIL, "hash", "Anna", CREATED_AT));
		assertThat(userRepository.findPasswordChangedAtById(saved.getId())).isEmpty();

		saved.changePassword("new-hash", Instant.parse("2026-01-02T10:00:00.789Z"));
		userRepository.saveAndFlush(saved);

		assertThat(userRepository.findPasswordChangedAtById(saved.getId()))
			.contains(Instant.parse("2026-01-02T10:00:00Z"));
	}

	@Test
	void shouldReturnEmptyPasswordChangeTimeForAMissingUser() {
		assertThat(userRepository.findPasswordChangedAtById(-1L)).isEmpty();
	}
}
