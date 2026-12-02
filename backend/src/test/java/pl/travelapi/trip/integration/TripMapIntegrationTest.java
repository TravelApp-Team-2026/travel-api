package pl.travelapi.trip.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.trip.domain.GeometryJson;
import pl.travelapi.trip.domain.TransportMode;
import pl.travelapi.trip.domain.Trip;
import pl.travelapi.trip.infrastructure.TripRepository;
import pl.travelapi.user.domain.User;
import pl.travelapi.user.infrastructure.UserRepository;

@IntegrationTest
class TripMapIntegrationTest {

	private static final String MAP_URL = "/api/v1/trips/map";
	private static final String OWNER_EMAIL = "anna-map@example.com";
	private static final String OTHER_EMAIL = "ola-map@example.com";
	private static final GeoPoint KRAKOW = new GeoPoint(50.06, 19.94);
	private static final GeoPoint BERLIN = new GeoPoint(52.52, 13.40);
	private static final GeoPoint PARIS = new GeoPoint(48.86, 2.35);

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;
	private final EntityManagerFactory entityManagerFactory;

	private String bearer;
	private String otherBearer;

	@Autowired
	TripMapIntegrationTest(MockMvc mockMvc, TripRepository tripRepository, UserRepository userRepository,
			EntityManagerFactory entityManagerFactory) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
		this.entityManagerFactory = entityManagerFactory;
	}

	@BeforeEach
	void registerUsers() throws Exception {
		bearer = "Bearer " + registerAndLogIn(OWNER_EMAIL, "Anna");
		otherBearer = "Bearer " + registerAndLogIn(OTHER_EMAIL, "Ola");
	}

	@AfterEach
	void cleanUp() {
		statistics().setStatisticsEnabled(false);
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldReturnOwnTripsNewestFirstWithStopsAndLegGeometry() throws Exception {
		saveTrip(OWNER_EMAIL, "Older", LocalDate.of(2026, 1, 10));
		saveTrip(OWNER_EMAIL, "Newer", LocalDate.of(2026, 6, 1));
		saveTrip(OTHER_EMAIL, "Not mine", LocalDate.of(2026, 7, 1));

		mockMvc.perform(get(MAP_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].title").value("Newer"))
			.andExpect(jsonPath("$[0].id").isNumber())
			.andExpect(jsonPath("$[0].startDate").value("2026-06-01"))
			.andExpect(jsonPath("$[0].waypoints.length()").value(3))
			.andExpect(jsonPath("$[0].waypoints[0].placeName").value("Kraków"))
			.andExpect(jsonPath("$[0].waypoints[2].placeName").value("Paryż"))
			.andExpect(jsonPath("$[0].waypoints[2].order").value(2))
			.andExpect(jsonPath("$[0].segments.length()").value(2))
			.andExpect(jsonPath("$[0].segments[1].order").value(1))
			.andExpect(jsonPath("$[0].segments[0].transportMode").value("TRAIN"))
			.andExpect(jsonPath("$[0].segments[0].distanceKm").value(100.0))
			.andExpect(jsonPath("$[0].segments[0].geometry.length()").value(2))
			.andExpect(jsonPath("$[0].segments[0].geometry[0].latitude").value(50.06))
			.andExpect(jsonPath("$[0].segments[0].geometry[1].longitude").value(13.40))
			.andExpect(jsonPath("$[0].description").doesNotExist())
			.andExpect(jsonPath("$[1].title").value("Older"));
	}

	@Test
	void shouldReturnEmptyListWhenUserHasNoTrips() throws Exception {
		saveTrip(OTHER_EMAIL, "Not mine", LocalDate.of(2026, 7, 1));

		mockMvc.perform(get(MAP_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void shouldMatchMapPathBeforeTripIdPath() throws Exception {
		mockMvc.perform(get(MAP_URL).header(HttpHeaders.AUTHORIZATION, otherBearer))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(jsonPath("$").isArray());
	}

	@Test
	void shouldRequireToken() throws Exception {
		mockMvc.perform(get(MAP_URL)).andExpect(status().isUnauthorized());
	}

	@Test
	void shouldUseSameNumberOfStatementsForOneTripAndForManyTrips() throws Exception {
		Statistics statistics = statistics();
		statistics.setStatisticsEnabled(true);
		saveTrip(OWNER_EMAIL, "First", LocalDate.of(2026, 1, 1));
		long statementsForOneTrip = statementsForMapRequest(statistics);

		saveTrip(OWNER_EMAIL, "Second", LocalDate.of(2026, 2, 1));
		saveTrip(OWNER_EMAIL, "Third", LocalDate.of(2026, 3, 1));
		saveTrip(OWNER_EMAIL, "Fourth", LocalDate.of(2026, 4, 1));
		long statementsForFourTrips = statementsForMapRequest(statistics);

		assertThat(statementsForOneTrip).isPositive();
		assertThat(statementsForFourTrips).isEqualTo(statementsForOneTrip);
	}

	@Test
	void shouldDocumentEndpointInSwagger() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/trips/map'].get").exists())
			.andExpect(jsonPath("$.paths['/api/v1/trips/map'].get.responses['200']").exists())
			.andExpect(jsonPath("$.components.schemas.TripMapResponse.properties.segments").exists());
	}

	private long statementsForMapRequest(Statistics statistics) throws Exception {
		statistics.clear();
		mockMvc.perform(get(MAP_URL).header(HttpHeaders.AUTHORIZATION, bearer)).andExpect(status().isOk());
		return statistics.getPrepareStatementCount();
	}

	private Statistics statistics() {
		return entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
	}

	private void saveTrip(String ownerEmail, String title, LocalDate startDate) {
		User owner = userRepository.findByEmail(ownerEmail).orElseThrow();
		Trip trip = Trip.create(owner, title, "Description", startDate, null);
		trip.addWaypoint(0, "Kraków", KRAKOW.latitude(), KRAKOW.longitude(), "PL", "Polska");
		trip.addWaypoint(1, "Berlin", BERLIN.latitude(), BERLIN.longitude(), "DE", "Niemcy");
		trip.addWaypoint(2, "Paryż", PARIS.latitude(), PARIS.longitude(), "FR", "Francja");
		trip.addSegment(0, TransportMode.TRAIN, new BigDecimal("100.00"), GeometryJson.write(List.of(KRAKOW, BERLIN)));
		trip.addSegment(1, TransportMode.PLANE, new BigDecimal("880.00"), GeometryJson.write(List.of(BERLIN, PARIS)));
		tripRepository.saveAndFlush(trip);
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
