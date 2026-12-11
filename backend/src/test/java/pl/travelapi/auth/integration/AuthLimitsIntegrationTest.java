package pl.travelapi.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.support.MutableClock;
import pl.travelapi.user.infrastructure.UserRepository;

/**
 * Runs in its own application context (see {@link IntegrationTest}): the limits are low and the clock is
 * moved by the test. Every test uses its own client addresses, because the counters live as long as the context.
 */
@IntegrationTest
@TestPropertySource(properties = {
		"app.auth.limits.login-per-account.max-attempts=3",
		"app.auth.limits.login-per-ip.max-attempts=6",
		"app.auth.limits.registration-per-ip.max-attempts=3" })
class AuthLimitsIntegrationTest {

	private static final String LOGIN_URL = "/api/v1/auth/login";
	private static final String REGISTER_URL = "/api/v1/auth/register";
	private static final int ACCOUNT_LIMIT = 3;
	private static final int IP_LIMIT = 6;
	private static final String EMAIL = "anna@example.com";
	private static final String PASSWORD = "secret-password";
	private static final String WRONG_PASSWORD = "wrong-password";

	private static final AtomicInteger NEXT_HOST = new AtomicInteger(1);

	/** Replaces the system clock in this context only. */
	@TestConfiguration(proxyBeanMethods = false)
	static class MovableClockConfiguration {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock();
		}
	}

	private final MockMvc mockMvc;
	private final UserRepository userRepository;
	private final MutableClock clock;

	@Autowired
	AuthLimitsIntegrationTest(MockMvc mockMvc, UserRepository userRepository, MutableClock clock) {
		this.mockMvc = mockMvc;
		this.userRepository = userRepository;
		this.clock = clock;
	}

	@AfterEach
	void cleanUp() {
		userRepository.deleteAll();
	}

	private static String freshIp() {
		return "192.0.2." + NEXT_HOST.getAndIncrement();
	}

	private static RequestPostProcessor fromIp(String ip) {
		return request -> {
			request.setRemoteAddr(ip);
			return request;
		};
	}

	private ResultActions login(String email, String password, String ip) throws Exception {
		return mockMvc.perform(post(LOGIN_URL)
				.with(fromIp(ip))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	private ResultActions register(String email, String ip) throws Exception {
		return mockMvc.perform(post(REGISTER_URL)
				.with(fromIp(ip))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Anna\"}".formatted(email, PASSWORD)));
	}

	private void createUser(String email) throws Exception {
		register(email, freshIp()).andExpect(status().isCreated());
	}

	private void failLogins(String email, String ip, int times) throws Exception {
		for (int i = 0; i < times; i++) {
			login(email, WRONG_PASSWORD, ip).andExpect(status().isUnauthorized());
		}
	}

	/** Fails the account limit, then returns {@code Retry-After} and the body of the first 429. */
	private String[] firstBlockedResponse(String email, String ip) throws Exception {
		failLogins(email, ip, ACCOUNT_LIMIT);
		MockHttpServletResponse response = login(email, WRONG_PASSWORD, ip)
			.andExpect(status().isTooManyRequests())
			.andReturn()
			.getResponse();
		return new String[] { response.getHeader("Retry-After"), response.getContentAsString() };
	}

	@Test
	void shouldBlockLoginAfterTheLimitEvenWithTheCorrectPasswordUntilTheBlockEnds() throws Exception {
		createUser(EMAIL);
		String ip = freshIp();
		failLogins(EMAIL, ip, ACCOUNT_LIMIT);

		login(EMAIL, WRONG_PASSWORD, ip)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "900"))
			.andExpect(jsonPath("$.title").value("Zbyt wiele prób"))
			.andExpect(jsonPath("$.detail").value("Zbyt wiele prób. Spróbuj ponownie za 15 min."));
		login(EMAIL, PASSWORD, ip).andExpect(status().isTooManyRequests());

		clock.advance(Duration.ofMinutes(15).plusSeconds(1));
		login(EMAIL, PASSWORD, ip).andExpect(status().isOk());
	}

	@Test
	void shouldLimitAnUnknownEmailExactlyLikeAnExistingOne() throws Exception {
		createUser(EMAIL);

		String[] existing = firstBlockedResponse(EMAIL, freshIp());
		String[] unknown = firstBlockedResponse("nobody@example.com", freshIp());

		assertThat(unknown).isEqualTo(existing);
	}

	@Test
	void shouldBlockAnAddressAfterTooManyFailedLoginsForDifferentEmails() throws Exception {
		String ip = freshIp();
		for (int i = 0; i < IP_LIMIT; i++) {
			failLogins("nobody-" + i + "@example.com", ip, 1);
		}

		login("another@example.com", WRONG_PASSWORD, ip)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().exists("Retry-After"));
		failLogins("another@example.com", freshIp(), 1);
	}

	@Test
	void shouldClearTheCounterOfTheEmailAndAddressAfterASuccessfulLogin() throws Exception {
		createUser(EMAIL);
		String ip = freshIp();

		failLogins(EMAIL, ip, ACCOUNT_LIMIT - 1);
		login(EMAIL, PASSWORD, ip).andExpect(status().isOk());
		failLogins(EMAIL, ip, ACCOUNT_LIMIT);

		login(EMAIL, WRONG_PASSWORD, ip).andExpect(status().isTooManyRequests());
	}

	@Test
	void shouldLimitRegistrationsPerAddressIncludingRejectedOnes() throws Exception {
		String ip = freshIp();

		register("a@example.com", ip).andExpect(status().isCreated());
		register("a@example.com", ip)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Nie udało się utworzyć konta. Jeśli masz już konto, zaloguj się."));
		register("b@example.com", ip).andExpect(status().isCreated());

		register("c@example.com", ip)
			.andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "3600"));
		assertThat(userRepository.findByEmail("c@example.com")).isEmpty();
		register("c@example.com", freshIp()).andExpect(status().isCreated());

		clock.advance(Duration.ofHours(1).plusSeconds(1));
		register("d@example.com", ip).andExpect(status().isCreated());
	}
}
