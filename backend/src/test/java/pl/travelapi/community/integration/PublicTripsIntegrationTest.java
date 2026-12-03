package pl.travelapi.community.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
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

/** Read-only trips of public travelers. More privacy cases are covered by T-046. */
@IntegrationTest
class PublicTripsIntegrationTest {

	private static final String TRAVELERS_URL = "/api/v1/community/travelers";
	private static final String ANNA_EMAIL = "anna-public-trips@example.com";
	private static final String BARTEK_EMAIL = "bartek-public-trips@example.com";
	private static final String OLA_EMAIL = "ola-public-trips@example.com";
	private static final String USER_NOT_FOUND = "Nie znaleziono użytkownika.";
	private static final String TRIP_NOT_FOUND = "Nie znaleziono podróży.";

	private static final String KRAKOW =
			"{\"placeName\":\"Kraków\",\"latitude\":50.06,\"longitude\":19.94,\"countryCode\":\"PL\",\"countryName\":\"Polska\"}";
	private static final String BERLIN =
			"{\"placeName\":\"Berlin\",\"latitude\":52.52,\"longitude\":13.40,\"countryCode\":\"DE\",\"countryName\":\"Niemcy\"}";
	private static final String MADRID =
			"{\"placeName\":\"Madryt\",\"latitude\":40.42,\"longitude\":-3.70,\"countryCode\":\"ES\",\"countryName\":\"Hiszpania\"}";

	/** No car legs, so the routing stub is not needed. */
	private static final String EUROPE_TRIP = """
			{"title":"Europa","description":"Pociągiem i samolotem.","startDate":"2026-05-01","endDate":"2026-05-10",
			 "waypoints":[%s,%s,%s],
			 "segments":[{"transportMode":"TRAIN"},{"transportMode":"PLANE"}]}
			""".formatted(KRAKOW, BERLIN, MADRID);
	private static final String SHORT_TRIP = """
			{"title":"%s","startDate":"%s","waypoints":[%s,%s],"segments":[{"transportMode":"TRAIN"}]}
			""";

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;

	private String annaBearer;
	private String bartekBearer;
	private String olaBearer;
	private long annaId;
	private long olaId;
	private long europeTripId;
	private long olderTripId;
	private long bartekTripId;
	private long olaTripId;

	@Autowired
	PublicTripsIntegrationTest(MockMvc mockMvc, TripRepository tripRepository, UserRepository userRepository) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
	}

	@BeforeEach
	void createTravelers() throws Exception {
		annaBearer = "Bearer " + registerAndLogIn(ANNA_EMAIL, "Anna");
		bartekBearer = "Bearer " + registerAndLogIn(BARTEK_EMAIL, "Bartek");
		olaBearer = "Bearer " + registerAndLogIn(OLA_EMAIL, "Ola");
		updateProfile(annaBearer, "{\"isPublic\":true}");
		updateProfile(bartekBearer, "{\"isPublic\":true}");
		annaId = idOf(ANNA_EMAIL);
		olaId = idOf(OLA_EMAIL);

		olderTripId = createTrip(annaBearer, SHORT_TRIP.formatted("Weekend", "2025-08-15", KRAKOW, BERLIN));
		europeTripId = createTrip(annaBearer, EUROPE_TRIP);
		bartekTripId = createTrip(bartekBearer, SHORT_TRIP.formatted("Bartka", "2026-03-01", BERLIN, KRAKOW));
		olaTripId = createTrip(olaBearer, SHORT_TRIP.formatted("Prywatna", "2026-04-01", KRAKOW, BERLIN));
	}

	@AfterEach
	void cleanUp() {
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldListTripsOfPublicTravelerNewestFirstWithoutPrivateData() throws Exception {
		String json = mockMvc.perform(get(tripsUrl(annaId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[*].id").value(Matchers.contains((int) europeTripId, (int) olderTripId)))
			.andExpect(jsonPath("$[0].title").value("Europa"))
			.andExpect(jsonPath("$[0].startDate").value("2026-05-01"))
			.andExpect(jsonPath("$[0].endDate").value("2026-05-10"))
			.andExpect(jsonPath("$[0].stopCount").value(3))
			.andExpect(jsonPath("$[0].totalDistanceKm").isNumber())
			.andExpect(jsonPath("$[1].title").value("Weekend"))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertNoOwnerData(json);
	}

	@Test
	void shouldReturnSameListAsOwnerSees() throws Exception {
		String ownList = mockMvc.perform(get("/api/v1/trips").header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		String publicList = mockMvc.perform(get(tripsUrl(annaId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(publicList).isEqualTo(ownList);
	}

	@Test
	void shouldReturnTripDetailsWithStopsAndGeometry() throws Exception {
		String json = mockMvc.perform(get(tripUrl(annaId, europeTripId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(europeTripId))
			.andExpect(jsonPath("$.title").value("Europa"))
			.andExpect(jsonPath("$.description").value("Pociągiem i samolotem."))
			.andExpect(jsonPath("$.waypoints[*].placeName").value(Matchers.contains("Kraków", "Berlin", "Madryt")))
			.andExpect(jsonPath("$.waypoints[2].countryCode").value("ES"))
			.andExpect(jsonPath("$.segments[0].transportMode").value("TRAIN"))
			.andExpect(jsonPath("$.segments[0].geometry.length()").value(2))
			.andExpect(jsonPath("$.segments[0].geometry[0].latitude").value(50.06))
			.andExpect(jsonPath("$.segments[1].transportMode").value("PLANE"))
			// a great-circle arc: Berlin - Madryt is about 1868 km, one piece per 100 km, so 19 pieces, 20 points
			.andExpect(jsonPath("$.segments[1].geometry.length()").value(20))
			.andExpect(jsonPath("$.segments[1].geometry[19].latitude").value(40.42))
			.andExpect(jsonPath("$.segments[1].geometry[19].longitude").value(-3.70))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertNoOwnerData(json);
		String ownTrip = mockMvc.perform(get("/api/v1/trips/" + europeTripId)
				.header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(json).isEqualTo(ownTrip);
	}

	@Test
	void shouldReturn404ForTripsOfPrivateOrMissingTraveler() throws Exception {
		mockMvc.perform(get(tripsUrl(olaId)).header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
		mockMvc.perform(get(tripUrl(olaId, olaTripId)).header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
		mockMvc.perform(get(tripsUrl(999_999)).header(HttpHeaders.AUTHORIZATION, annaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
	}

	@Test
	void shouldHideTripsImmediatelyAfterSwitchingToPrivate() throws Exception {
		mockMvc.perform(get(tripsUrl(annaId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk());
		mockMvc.perform(get(tripUrl(annaId, europeTripId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isOk());

		updateProfile(annaBearer, "{\"isPublic\":false}");

		mockMvc.perform(get(tripsUrl(annaId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
		mockMvc.perform(get(tripUrl(annaId, europeTripId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
	}

	@Test
	void shouldReturn404ForTripOfAnotherUserUnderPublicTraveler() throws Exception {
		mockMvc.perform(get(tripUrl(annaId, bartekTripId)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(TRIP_NOT_FOUND));
		mockMvc.perform(get(tripUrl(annaId, olaTripId)).header(HttpHeaders.AUTHORIZATION, bartekBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(TRIP_NOT_FOUND));
		mockMvc.perform(get(tripUrl(annaId, 999_999)).header(HttpHeaders.AUTHORIZATION, olaBearer))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(TRIP_NOT_FOUND));
	}

	@Test
	void shouldRequireToken() throws Exception {
		mockMvc.perform(get(tripsUrl(annaId))).andExpect(status().isUnauthorized());
		mockMvc.perform(get(tripUrl(annaId, europeTripId))).andExpect(status().isUnauthorized());
	}

	@Test
	void shouldDocumentEndpointsInSwagger() throws Exception {
		String trips = "$.paths['/api/v1/community/travelers/{userId}/trips'].get";
		String trip = "$.paths['/api/v1/community/travelers/{userId}/trips/{tripId}'].get";
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath(trips + ".responses['200']").exists())
			.andExpect(jsonPath(trips + ".responses['404']").exists())
			.andExpect(jsonPath(trips + ".description").value(Matchers.containsString("GET /api/v1/trips")))
			.andExpect(jsonPath(trip + ".responses['200']").exists())
			.andExpect(jsonPath(trip + ".responses['404'].description")
				.value(Matchers.containsString("Nie znaleziono podróży.")))
			.andExpect(jsonPath(trip + ".description").value(Matchers.containsString("GET /api/v1/trips/{id}")));
	}

	private static void assertNoOwnerData(String json) {
		assertThat(json).doesNotContain(ANNA_EMAIL, "email", "passwordHash", "userId", "user");
	}

	private static String tripsUrl(long userId) {
		return TRAVELERS_URL + "/" + userId + "/trips";
	}

	private static String tripUrl(long userId, long tripId) {
		return tripsUrl(userId) + "/" + tripId;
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

	private long createTrip(String authorization, String body) throws Exception {
		String response = mockMvc.perform(post("/api/v1/trips").header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return ((Number) JsonPath.read(response, "$.id")).longValue();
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
