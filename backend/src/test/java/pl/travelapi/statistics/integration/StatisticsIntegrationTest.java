package pl.travelapi.statistics.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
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

@IntegrationTest
class StatisticsIntegrationTest {

	private static final String STATISTICS_URL = "/api/v1/statistics";
	private static final String[] MODES = { "CAR", "PLANE", "TRAIN", "OTHER" };

	private static final String KRAKOW = place("Kraków", 50.06, 19.94, "PL", "Polska");
	private static final String KRAKOW_LOWER_CASE = place("kraków ", 50.06, 19.94, "PL", "Polska");
	private static final String LODZ_UPPER_CASE = place("ŁÓDŹ", 51.76, 19.46, "PL", "Polska");
	private static final String LODZ_LOWER_CASE = place("łódź", 51.76, 19.46, "PL", "Polska");
	private static final String BERLIN = place("Berlin", 52.52, 13.40, "DE", "Niemcy");
	private static final String PRAGUE = place("Praga", 50.08, 14.44, "CZ", "Czechy");
	private static final String VIENNA = place("Wiedeń", 48.21, 16.37, "AT", "Austria");
	private static final String PARIS = place("Paryż", 48.86, 2.35, "FR", "Francja");
	private static final String MADRID = place("Madryt", 40.42, -3.70, "ES", "Hiszpania");

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;

	private String bearer;
	private String otherBearer;

	@Autowired
	StatisticsIntegrationTest(MockMvc mockMvc, TripRepository tripRepository, UserRepository userRepository) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
	}

	@BeforeEach
	void registerUsers() throws Exception {
		bearer = "Bearer " + registerAndLogIn("anna-statistics@example.com", "Anna");
		otherBearer = "Bearer " + registerAndLogIn("ola-statistics@example.com", "Ola");
	}

	@AfterEach
	void cleanUp() {
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldReturnZerosAndEmptyListsWithoutTrips() throws Exception {
		mockMvc.perform(get(STATISTICS_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(0))
			.andExpect(jsonPath("$.totalDistanceKm").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.CAR").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.PLANE").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.TRAIN").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.OTHER").value(0))
			.andExpect(jsonPath("$.visitedCountriesCount").value(0))
			.andExpect(jsonPath("$.visitedCountries.length()").value(0))
			.andExpect(jsonPath("$.visitedPlacesCount").value(0))
			.andExpect(jsonPath("$.availableYears.length()").value(0));
	}

	@Test
	void shouldAggregateWholeHistory() throws Exception {
		AnnasTrips trips = createAnnasTrips();

		String json = mockMvc.perform(get(STATISTICS_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(3))
			// Kraków (twice, different case and space), Łódź (twice, different case), Berlin, Praga, Wiedeń
			.andExpect(jsonPath("$.visitedPlacesCount").value(5))
			.andExpect(jsonPath("$.visitedCountriesCount").value(4))
			.andExpect(jsonPath("$.visitedCountries[*].code").value(Matchers.contains("PL", "AT", "CZ", "DE")))
			.andExpect(jsonPath("$.visitedCountries[0].tripCount").value(3))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2026, 2025)))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(decimalAt(json, "$.totalDistanceKm"))
			.isEqualByComparingTo(trips.sylwester().total().add(trips.praga().total()).add(trips.morawy().total()));
		assertThat(decimalAt(json, "$.distanceByTransportMode.TRAIN")).isEqualByComparingTo(trips.sylwester().leg(0));
		assertThat(decimalAt(json, "$.distanceByTransportMode.PLANE")).isEqualByComparingTo(trips.sylwester().leg(1));
		assertThat(decimalAt(json, "$.distanceByTransportMode.CAR")).isEqualByComparingTo(trips.praga().leg(0));
		assertThat(decimalAt(json, "$.distanceByTransportMode.OTHER")).isEqualByComparingTo(trips.morawy().leg(0));
		assertThat(sumOfModes(json)).isEqualByComparingTo(decimalAt(json, "$.totalDistanceKm"));
	}

	@Test
	void shouldFilterByStartYearButKeepAllAvailableYears() throws Exception {
		AnnasTrips trips = createAnnasTrips();

		String json = mockMvc.perform(get(STATISTICS_URL).param("year", "2026")
				.header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			// trips starting on the first and the last day of 2026
			.andExpect(jsonPath("$.totalTrips").value(2))
			.andExpect(jsonPath("$.visitedPlacesCount").value(4))
			.andExpect(jsonPath("$.visitedCountries[*].code").value(Matchers.contains("PL", "AT", "CZ")))
			.andExpect(jsonPath("$.distanceByTransportMode.TRAIN").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.PLANE").value(0))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2026, 2025)))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(decimalAt(json, "$.totalDistanceKm"))
			.isEqualByComparingTo(trips.praga().total().add(trips.morawy().total()));
		assertThat(sumOfModes(json)).isEqualByComparingTo(decimalAt(json, "$.totalDistanceKm"));

		mockMvc.perform(get(STATISTICS_URL).param("year", "2024").header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(0))
			.andExpect(jsonPath("$.totalDistanceKm").value(0))
			.andExpect(jsonPath("$.visitedPlacesCount").value(0))
			.andExpect(jsonPath("$.visitedCountries.length()").value(0))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2026, 2025)));
	}

	@Test
	void shouldNotCountTripsOfOtherUsers() throws Exception {
		createAnnasTrips();
		createTrip(otherBearer, body("Ola", "2024-03-01", List.of(PARIS, MADRID), List.of("PLANE")));

		mockMvc.perform(get(STATISTICS_URL).header(HttpHeaders.AUTHORIZATION, otherBearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(1))
			.andExpect(jsonPath("$.visitedPlacesCount").value(2))
			.andExpect(jsonPath("$.visitedCountries[*].code").value(Matchers.containsInAnyOrder("FR", "ES")))
			.andExpect(jsonPath("$.distanceByTransportMode.TRAIN").value(0))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2024)));
		mockMvc.perform(get(STATISTICS_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(3))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2026, 2025)));
	}

	@Test
	void shouldRejectInvalidYear() throws Exception {
		mockMvc.perform(get(STATISTICS_URL).param("year", "1800").header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.year").value("Rok musi być liczbą od 1900 do 2100."));
	}

	@Test
	void shouldRequireToken() throws Exception {
		mockMvc.perform(get(STATISTICS_URL)).andExpect(status().isUnauthorized());
	}

	@Test
	void shouldDocumentEndpointAndRulesInSwagger() throws Exception {
		String schemas = "$.components.schemas.";
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/statistics'].get").exists())
			.andExpect(jsonPath("$.paths['/api/v1/statistics'].get.parameters[0].name").value("year"))
			.andExpect(jsonPath("$.paths['/api/v1/statistics'].get.responses['400']").exists())
			.andExpect(jsonPath("$.paths['/api/v1/statistics'].get.description")
				.value(Matchers.containsString("ta sama nazwa miejsca i ten sam kraj")))
			.andExpect(jsonPath("$.paths['/api/v1/statistics'].get.description")
				.value(Matchers.containsString("według daty rozpoczęcia")))
			.andExpect(jsonPath(schemas + "StatisticsResponse.properties.availableYears").exists())
			.andExpect(jsonPath(schemas + "StatisticsResponse.properties.visitedPlacesCount").exists())
			.andExpect(jsonPath(schemas + "DistanceByTransportModeResponse.required")
				.value(Matchers.containsInAnyOrder(MODES)));
	}

	/**
	 * Sylwester (2025-12-30): Kraków -TRAIN- Berlin -PLANE- łódź. Praga (2026-01-01): "kraków " -CAR- Praga.
	 * Morawy (2026-12-31): Wiedeń -OTHER- ŁÓDŹ. No road route is prepared, so the car leg is a straight line.
	 */
	private AnnasTrips createAnnasTrips() throws Exception {
		return new AnnasTrips(
				createTrip(bearer, body("Sylwester", "2025-12-30", List.of(KRAKOW, BERLIN, LODZ_LOWER_CASE),
						List.of("TRAIN", "PLANE"))),
				createTrip(bearer, body("Praga", "2026-01-01", List.of(KRAKOW_LOWER_CASE, PRAGUE), List.of("CAR"))),
				createTrip(bearer, body("Morawy", "2026-12-31", List.of(VIENNA, LODZ_UPPER_CASE), List.of("OTHER"))));
	}

	private record AnnasTrips(SavedTrip sylwester, SavedTrip praga, SavedTrip morawy) {
	}

	/** Distances returned when the trip was saved. */
	private record SavedTrip(String json) {

		BigDecimal total() {
			return decimalAt(json, "$.totalDistanceKm");
		}

		BigDecimal leg(int order) {
			return decimalAt(json, "$.segments[" + order + "].distanceKm");
		}
	}

	private SavedTrip createTrip(String authorization, String body) throws Exception {
		String json = mockMvc.perform(post("/api/v1/trips").header(HttpHeaders.AUTHORIZATION, authorization)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return new SavedTrip(json);
	}

	private static BigDecimal sumOfModes(String json) {
		BigDecimal sum = BigDecimal.ZERO;
		for (String mode : MODES) {
			sum = sum.add(decimalAt(json, "$.distanceByTransportMode." + mode));
		}
		return sum;
	}

	private static BigDecimal decimalAt(String json, String path) {
		Number value = JsonPath.read(json, path);
		return new BigDecimal(value.toString());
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

	private static String place(String name, double latitude, double longitude, String countryCode,
			String countryName) {
		return "{\"placeName\":\"%s\",\"latitude\":%s,\"longitude\":%s,\"countryCode\":\"%s\",\"countryName\":\"%s\"}"
			.formatted(name, latitude, longitude, countryCode, countryName);
	}

	private static String body(String title, String startDate, List<String> waypoints, List<String> modes) {
		String segments = modes.stream()
			.map(mode -> "{\"transportMode\":\"" + mode + "\"}")
			.collect(Collectors.joining(","));
		return "{\"title\":\"%s\",\"startDate\":\"%s\",\"waypoints\":[%s],\"segments\":[%s]}"
			.formatted(title, startDate, String.join(",", waypoints), segments);
	}
}
