package pl.travelapi.community.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.trip.infrastructure.TripRepository;
import pl.travelapi.user.infrastructure.UserRepository;

@IntegrationTest
class CommunityIntegrationTest {

	private static final String TRAVELERS_URL = "/api/v1/community/travelers";
	private static final String ANNA_EMAIL = "anna-community@example.com";
	private static final String BARTEK_EMAIL = "bartek-community@example.com";
	private static final String OLA_EMAIL = "ola-community@example.com";
	private static final String NOT_FOUND = "Nie znaleziono użytkownika.";
	private static final String TRIP_BODY = """
			{"title":"%s","startDate":"2026-05-01",
			 "waypoints":[
			   {"placeName":"Kraków","latitude":50.06,"longitude":19.94,"countryCode":"PL","countryName":"Polska"},
			   {"placeName":"Berlin","latitude":52.52,"longitude":13.40,"countryCode":"DE","countryName":"Niemcy"}],
			 "segments":[{"transportMode":"TRAIN"}]}
			""";

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;

	private String annaBearer;
	private String olaBearer;

	@Autowired
	CommunityIntegrationTest(MockMvc mockMvc, TripRepository tripRepository, UserRepository userRepository) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
	}

	@BeforeEach
	void createTravelers() throws Exception {
		annaBearer = "Bearer " + registerAndLogIn(ANNA_EMAIL, "Anna Kowalska");
		String bartekBearer = "Bearer " + registerAndLogIn(BARTEK_EMAIL, "Bartek 100%_pewny");
		olaBearer = "Bearer " + registerAndLogIn(OLA_EMAIL, "Ola Prywatna");
		updateProfile(annaBearer, "{\"bio\":\"Podróżuję głównie pociągiem.\",\"isPublic\":true}");
		updateProfile(bartekBearer, "{\"isPublic\":true}");
		createTrip(annaBearer, "Pierwsza");
		createTrip(annaBearer, "Druga");
		createTrip(olaBearer, "Prywatna");
	}

	@AfterEach
	void cleanUp() {
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldListOnlyPublicTravelersWithTripCountAndWithoutEmail() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].id").isNumber())
			.andExpect(jsonPath("$[0].displayName").value("Anna Kowalska"))
			.andExpect(jsonPath("$[0].tripCount").value(2))
			.andExpect(jsonPath("$[0].email").doesNotExist())
			.andExpect(jsonPath("$[1].displayName").value("Bartek 100%_pewny"))
			.andExpect(jsonPath("$[1].tripCount").value(0));
	}

	@Test
	void shouldFilterByNameIgnoringCaseAndSpaces() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL).param("q", "  KOWAL ").header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].displayName").value("Anna Kowalska"));
	}

	@Test
	void shouldTreatPercentAndUnderscoreAsPlainText() throws Exception {
		for (String query : List.of("%", "_", "%_")) {
			mockMvc.perform(get(TRAVELERS_URL).param("q", query).header(HttpHeaders.AUTHORIZATION, olaBearer))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].displayName").value("Bartek 100%_pewny"));
		}
	}

	@Test
	void shouldNotFindPrivateTravelerByName() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL).param("q", "Ola").header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void shouldReturnPublicProfileWithBioAndStatisticsWithoutPrivateData() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL + "/" + idOf(ANNA_EMAIL)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.displayName").value("Anna Kowalska"))
			.andExpect(jsonPath("$.bio").value("Podróżuję głównie pociągiem."))
			.andExpect(jsonPath("$.statistics.totalTrips").value(2))
			.andExpect(jsonPath("$.statistics.distanceByTransportMode").exists())
			.andExpect(jsonPath("$.statistics.visitedCountries").isArray())
			.andExpect(jsonPath("$.email").doesNotExist())
			.andExpect(jsonPath("$.passwordHash").doesNotExist())
			.andExpect(jsonPath("$.isPublic").doesNotExist());
	}

	@Test
	void shouldReturnSame404ForPrivateAndMissingProfile() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL + "/" + idOf(OLA_EMAIL)).header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(NOT_FOUND));
		mockMvc.perform(get(TRAVELERS_URL + "/999999").header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(NOT_FOUND));
	}

	@Test
	void shouldHideTravelerImmediatelyAfterSwitchingToPrivate() throws Exception {
		updateProfile(annaBearer, "{\"isPublic\":false}");

		mockMvc.perform(get(TRAVELERS_URL).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].displayName").value("Bartek 100%_pewny"));
		mockMvc.perform(get(TRAVELERS_URL + "/" + idOf(ANNA_EMAIL)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isNotFound());
	}

	@Test
	void shouldRequireToken() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(TRAVELERS_URL + "/" + idOf(ANNA_EMAIL))).andExpect(status().isUnauthorized());
	}

	@Test
	void shouldDocumentEndpointsInSwagger() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/community/travelers'].get").exists())
			.andExpect(jsonPath("$.paths['/api/v1/community/travelers/{userId}'].get").exists())
			.andExpect(jsonPath("$.paths['/api/v1/community/travelers/{userId}'].get.responses['404']").exists())
			.andExpect(jsonPath("$.components.schemas.TravelerListResponse.properties.tripCount").exists())
			.andExpect(jsonPath("$.components.schemas.PublicProfileResponse.properties.statistics").exists());
	}

	private long idOf(String email) {
		return userRepository.findByEmail(email).orElseThrow().getId();
	}

	private void updateProfile(String authorization, String body) throws Exception {
		mockMvc.perform(patch("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isOk());
	}

	private void createTrip(String authorization, String title) throws Exception {
		mockMvc.perform(post("/api/v1/trips").header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON)
				.content(TRIP_BODY.formatted(title)))
			.andExpect(status().isCreated());
	}

	private String registerAndLogIn(String email, String displayName) throws Exception {
		mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"secret-password\",\"displayName\":\"%s\"}"
					.formatted(email, displayName)))
			.andExpect(status().isCreated());
		String response = mockMvc.perform(post("/api/v1/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"secret-password\"}".formatted(email)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(response, "$.accessToken");
	}
}
