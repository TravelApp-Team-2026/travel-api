package pl.travelapi.user.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pl.travelapi.shared.security.JwtProperties;
import pl.travelapi.shared.security.JwtTokenService;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.user.infrastructure.UserRepository;

@IntegrationTest
class UserPasswordIntegrationTest {

	private static final String PASSWORD_URL = "/api/v1/users/me/password";
	private static final String PROFILE_URL = "/api/v1/users/me";
	private static final String EMAIL = "anna@example.com";
	private static final String OLD_PASSWORD = "old-password-1";
	private static final String NEW_PASSWORD = "new-password-2";

	private final MockMvc mockMvc;
	private final UserRepository userRepository;
	private final JwtEncoder jwtEncoder;
	private final JwtProperties jwtProperties;

	@Autowired
	UserPasswordIntegrationTest(MockMvc mockMvc, UserRepository userRepository, JwtEncoder jwtEncoder,
			JwtProperties jwtProperties) {
		this.mockMvc = mockMvc;
		this.userRepository = userRepository;
		this.jwtEncoder = jwtEncoder;
		this.jwtProperties = jwtProperties;
	}

	@AfterEach
	void cleanUp() {
		userRepository.deleteAll();
	}

	private long registerUser(String email) throws Exception {
		mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Anna\"}".formatted(email, OLD_PASSWORD)))
			.andExpect(status().isCreated());
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	/** A token issued a minute ago, so it is older than any password change made during the test. */
	private String tokenIssuedAMinuteAgo(long userId) {
		Clock minuteAgo = Clock.fixed(Instant.now().minusSeconds(60), ZoneOffset.UTC);
		return new JwtTokenService(jwtEncoder, jwtProperties, minuteAgo).issue(userId).value();
	}

	private ResultActions changePassword(String token, String currentPassword, String newPassword) throws Exception {
		return mockMvc.perform(put(PASSWORD_URL)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(currentPassword, newPassword)));
	}

	private ResultActions readProfile(String token) throws Exception {
		return mockMvc.perform(get(PROFILE_URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	@Test
	void shouldChangeThePasswordAndRevokeOlderTokens() throws Exception {
		long userId = registerUser(EMAIL);
		String oldToken = tokenIssuedAMinuteAgo(userId);

		String body = changePassword(oldToken, OLD_PASSWORD, NEW_PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.user.email").value(EMAIL))
			.andExpect(jsonPath("$.passwordHash").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String newToken = JsonPath.read(body, "$.accessToken");

		assertThat(body)
			.doesNotContain(OLD_PASSWORD)
			.doesNotContain(NEW_PASSWORD)
			.doesNotContain(userRepository.findById(userId).orElseThrow().getPasswordHash());
		readProfile(oldToken).andExpect(status().isUnauthorized());
		readProfile(newToken).andExpect(status().isOk());
		login(EMAIL, OLD_PASSWORD).andExpect(status().isUnauthorized());
		login(EMAIL, NEW_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void shouldNotRevokeTokensOfOtherUsers() throws Exception {
		long annaId = registerUser(EMAIL);
		long bobId = registerUser("bob@example.com");
		String bobToken = tokenIssuedAMinuteAgo(bobId);

		changePassword(tokenIssuedAMinuteAgo(annaId), OLD_PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

		readProfile(bobToken).andExpect(status().isOk());
	}

	@Test
	void shouldAnswer400NotUnauthorizedForAWrongCurrentPasswordAndKeepTheToken() throws Exception {
		String token = tokenIssuedAMinuteAgo(registerUser(EMAIL));

		changePassword(token, "wrong-password", NEW_PASSWORD)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.currentPassword").value("Obecne hasło jest nieprawidłowe."));

		readProfile(token).andExpect(status().isOk());
		login(EMAIL, OLD_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void shouldRejectANewPasswordEqualToTheCurrentOne() throws Exception {
		String token = tokenIssuedAMinuteAgo(registerUser(EMAIL));

		changePassword(token, OLD_PASSWORD, OLD_PASSWORD)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.newPassword").value("Nowe hasło musi się różnić od obecnego."));

		readProfile(token).andExpect(status().isOk());
	}

	@Test
	void shouldValidateTheNewPasswordLikeRegistration() throws Exception {
		String token = tokenIssuedAMinuteAgo(registerUser(EMAIL));

		changePassword(token, OLD_PASSWORD, "short")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.newPassword").value("Hasło musi mieć od 8 do 64 znaków."));
		changePassword(token, OLD_PASSWORD, "p".repeat(65))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.newPassword").value("Hasło musi mieć od 8 do 64 znaków."));
		// 37 characters but 74 bytes in UTF-8
		changePassword(token, OLD_PASSWORD, "ą".repeat(37))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.newPassword")
				.value("Hasło jest zbyt długie. Skróć je lub użyj mniej znaków specjalnych i polskich liter."));

		login(EMAIL, OLD_PASSWORD).andExpect(status().isOk());
	}

	@Test
	void shouldReturn401WithoutToken() throws Exception {
		mockMvc.perform(put(PASSWORD_URL)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(OLD_PASSWORD, NEW_PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void shouldReturn404WhenTheAccountWasDeleted() throws Exception {
		String token = tokenIssuedAMinuteAgo(registerUser(EMAIL));
		userRepository.deleteAll();

		changePassword(token, OLD_PASSWORD, NEW_PASSWORD)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Nie znaleziono użytkownika."));
	}
}
