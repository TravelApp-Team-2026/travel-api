package pl.travelapi.statistics.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.support.StubCarRouteProvider;
import pl.travelapi.trip.infrastructure.TripRepository;
import pl.travelapi.user.infrastructure.UserRepository;

/**
 * Statistics and visited countries of a prepared data set, compared with values computed independently
 * (not read from the API): trips in two years, with legs of every transport mode.
 */
@IntegrationTest
class StatisticsAggregationIntegrationTest {

	private static final String STATISTICS_URL = "/api/v1/statistics";
	private static final String VISITED_URL = "/api/v1/countries/visited";

	private static final Stop KRAKOW = new Stop("Kraków", 50.06, 19.94, "PL", "Polska");
	private static final Stop WROCLAW = new Stop("Wrocław", 51.11, 17.03, "PL", "Polska");
	private static final Stop WARSAW = new Stop("Warszawa", 52.23, 21.01, "PL", "Polska");
	private static final Stop BERLIN = new Stop("Berlin", 52.52, 13.40, "DE", "Niemcy");
	private static final Stop PARIS = new Stop("Paryż", 48.86, 2.35, "FR", "Francja");
	private static final Stop BRUSSELS = new Stop("Bruksela", 50.85, 4.35, "BE", "Belgia");
	private static final Stop PRAGUE = new Stop("Praga", 50.08, 14.44, "CZ", "Czechy");
	private static final Stop VIENNA = new Stop("Wiedeń", 48.21, 16.37, "AT", "Austria");
	private static final Stop MADRID = new Stop("Madryt", 40.42, -3.70, "ES", "Hiszpania");

	/* Road distances returned by the routing stub in place of OSRM. */
	private static final double ROAD_KRAKOW_WROCLAW_KM = 272.40;
	private static final double ROAD_KRAKOW_PRAGUE_KM = 538.60;

	/*
	 * Great-circle distances (sphere with the mean Earth radius 6371.0088 km), computed independently with
	 * the spherical Vincenty formula, saved with 2 decimal places:
	 * Wrocław - Berlin 294.6449 km, Warszawa - Paryż 1366.4092 km, Paryż - Bruksela 263.6474 km,
	 * Praga - Wiedeń 250.8680 km, Berlin - Madryt 1868.4078 km.
	 *
	 * 2025: Majówka  Kraków -CAR 272.40- Wrocław -TRAIN 294.64- Berlin
	 *       Paryż    Warszawa -PLANE 1366.41- Paryż -OTHER 263.65- Bruksela
	 * 2026: Praga    Kraków -CAR 538.60- Praga -TRAIN 250.87- Wiedeń
	 *       Hiszpania Berlin -PLANE 1868.41- Madryt
	 */
	private static final Expected YEAR_2025 = new Expected(2, "2197.10", "272.40", "1366.41", "294.64", "263.65",
			// Kraków, Wrocław, Berlin, Warszawa, Paryż, Bruksela
			6, List.of(new Country("PL", "Polska", 2), new Country("BE", "Belgia", 1),
					new Country("FR", "Francja", 1), new Country("DE", "Niemcy", 1)));

	private static final Expected YEAR_2026 = new Expected(2, "2657.88", "538.60", "1868.41", "250.87", "0",
			// Kraków, Praga, Wiedeń, Berlin, Madryt
			5, List.of(new Country("AT", "Austria", 1), new Country("CZ", "Czechy", 1),
					new Country("ES", "Hiszpania", 1), new Country("DE", "Niemcy", 1),
					new Country("PL", "Polska", 1)));

	/* Sums of both years; Kraków and Berlin are visited in both years but count as one place each. */
	private static final Expected WHOLE_HISTORY = new Expected(4, "4854.98", "811.00", "3234.82", "545.51",
			"263.65", 9, List.of(new Country("PL", "Polska", 3), new Country("DE", "Niemcy", 2),
					new Country("AT", "Austria", 1), new Country("BE", "Belgia", 1), new Country("CZ", "Czechy", 1),
					new Country("FR", "Francja", 1), new Country("ES", "Hiszpania", 1)));

	private static final Expected NOTHING = new Expected(0, "0", "0", "0", "0", "0", 0, List.of());

	private static final List<Integer> YEARS_WITH_TRIPS = List.of(2026, 2025);

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;
	private final StubCarRouteProvider carRoutes;

	private String bearer;

	@Autowired
	StatisticsAggregationIntegrationTest(MockMvc mockMvc, TripRepository tripRepository,
			UserRepository userRepository, StubCarRouteProvider carRoutes) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
		this.carRoutes = carRoutes;
	}

	@BeforeEach
	void setUp() throws Exception {
		bearer = "Bearer " + registerAndLogIn("ewa-aggregation@example.com");
	}

	@AfterEach
	void cleanUp() {
		carRoutes.reset();
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldAggregatePreparedTripsForWholeHistory() throws Exception {
		createPreparedTrips();

		expectStatistics(get(STATISTICS_URL), WHOLE_HISTORY, YEARS_WITH_TRIPS);
		expectVisitedCountries(get(VISITED_URL), WHOLE_HISTORY.countries());
	}

	@Test
	void shouldAggregatePreparedTripsForEachYear() throws Exception {
		createPreparedTrips();

		expectStatistics(get(STATISTICS_URL).param("year", "2025"), YEAR_2025, YEARS_WITH_TRIPS);
		expectVisitedCountries(get(VISITED_URL).param("year", "2025"), YEAR_2025.countries());

		expectStatistics(get(STATISTICS_URL).param("year", "2026"), YEAR_2026, YEARS_WITH_TRIPS);
		expectVisitedCountries(get(VISITED_URL).param("year", "2026"), YEAR_2026.countries());
	}

	@Test
	void shouldReturnZerosForYearWithoutTripsButKeepAvailableYears() throws Exception {
		createPreparedTrips();

		expectStatistics(get(STATISTICS_URL).param("year", "2024"), NOTHING, YEARS_WITH_TRIPS);
		expectVisitedCountries(get(VISITED_URL).param("year", "2024"), List.of());
	}

	@Test
	void shouldCountThreeCountriesForTripPlDeEs() throws Exception {
		createTrip(body("Europa", "2026-05-01", List.of(KRAKOW, BERLIN, MADRID), List.of("TRAIN", "PLANE")));
		List<Country> countries = List.of(new Country("ES", "Hiszpania", 1), new Country("DE", "Niemcy", 1),
				new Country("PL", "Polska", 1));

		expectVisitedCountries(get(VISITED_URL), countries);
		mockMvc.perform(get(STATISTICS_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(1))
			.andExpect(jsonPath("$.visitedCountriesCount").value(3))
			.andExpect(jsonPath("$.visitedCountries.length()").value(3))
			.andExpect(jsonPath("$.visitedCountries[*].code").value(Matchers.contains("ES", "DE", "PL")))
			.andExpect(jsonPath("$.visitedCountries[*].tripCount").value(Matchers.contains(1, 1, 1)));
	}

	@Test
	void shouldReturnZerosAndEmptyListsForEmptyAccountWithYear() throws Exception {
		expectStatistics(get(STATISTICS_URL).param("year", "2026"), NOTHING, List.of());
		expectVisitedCountries(get(VISITED_URL).param("year", "2026"), List.of());
	}

	/** Two trips in 2025 and two in 2026, see the distances above. */
	private void createPreparedTrips() throws Exception {
		carRoutes.willReturn(KRAKOW.point(), WROCLAW.point(),
				Route.of(List.of(KRAKOW.point(), WROCLAW.point()), ROAD_KRAKOW_WROCLAW_KM));
		carRoutes.willReturn(KRAKOW.point(), PRAGUE.point(),
				Route.of(List.of(KRAKOW.point(), PRAGUE.point()), ROAD_KRAKOW_PRAGUE_KM));

		createTrip(body("Majówka", "2025-05-01", List.of(KRAKOW, WROCLAW, BERLIN), List.of("CAR", "TRAIN")));
		createTrip(body("Paryż", "2025-09-10", List.of(WARSAW, PARIS, BRUSSELS), List.of("PLANE", "OTHER")));
		createTrip(body("Praga", "2026-02-14", List.of(KRAKOW, PRAGUE, VIENNA), List.of("CAR", "TRAIN")));
		createTrip(body("Hiszpania", "2026-07-01", List.of(BERLIN, MADRID), List.of("PLANE")));
	}

	private void expectStatistics(MockHttpServletRequestBuilder request, Expected expected,
			List<Integer> availableYears) throws Exception {
		String json = mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(expected.trips()))
			.andExpect(jsonPath("$.visitedPlacesCount").value(expected.places()))
			.andExpect(jsonPath("$.visitedCountriesCount").value(expected.countries().size()))
			.andExpect(jsonPath("$.visitedCountries.length()").value(expected.countries().size()))
			.andExpect(jsonPath("$.availableYears").value(Matchers.equalTo(availableYears)))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(decimalAt(json, "$.totalDistanceKm")).isEqualByComparingTo(expected.totalKm());
		assertThat(decimalAt(json, "$.distanceByTransportMode.CAR")).isEqualByComparingTo(expected.carKm());
		assertThat(decimalAt(json, "$.distanceByTransportMode.PLANE")).isEqualByComparingTo(expected.planeKm());
		assertThat(decimalAt(json, "$.distanceByTransportMode.TRAIN")).isEqualByComparingTo(expected.trainKm());
		assertThat(decimalAt(json, "$.distanceByTransportMode.OTHER")).isEqualByComparingTo(expected.otherKm());
		List<Country> countries = JsonPath.<List<Map<String, Object>>>read(json, "$.visitedCountries")
			.stream()
			.map(Country::of)
			.toList();
		assertThat(countries).containsExactlyElementsOf(expected.countries());
	}

	private void expectVisitedCountries(MockHttpServletRequestBuilder request, List<Country> expected)
			throws Exception {
		String json = mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();

		List<Country> countries = JsonPath.<List<Map<String, Object>>>read(json, "$")
			.stream()
			.map(Country::of)
			.toList();
		assertThat(countries).containsExactlyElementsOf(expected);
	}

	private void createTrip(String body) throws Exception {
		mockMvc.perform(post("/api/v1/trips").header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
			.andExpect(status().isCreated());
	}

	private String registerAndLogIn(String email) throws Exception {
		mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"secret-password\",\"displayName\":\"Ewa\"}"
					.formatted(email)))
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

	private static BigDecimal decimalAt(String json, String path) {
		Number value = JsonPath.read(json, path);
		return new BigDecimal(value.toString());
	}

	private static String body(String title, String startDate, List<Stop> stops, List<String> modes) {
		String waypoints = stops.stream().map(Stop::json).collect(Collectors.joining(","));
		String segments = modes.stream()
			.map(mode -> "{\"transportMode\":\"" + mode + "\"}")
			.collect(Collectors.joining(","));
		return "{\"title\":\"%s\",\"startDate\":\"%s\",\"waypoints\":[%s],\"segments\":[%s]}"
			.formatted(title, startDate, waypoints, segments);
	}

	private record Stop(String name, double latitude, double longitude, String countryCode, String countryName) {

		GeoPoint point() {
			return new GeoPoint(latitude, longitude);
		}

		String json() {
			return "{\"placeName\":\"%s\",\"latitude\":%s,\"longitude\":%s,\"countryCode\":\"%s\",\"countryName\":\"%s\"}"
				.formatted(name, latitude, longitude, countryCode, countryName);
		}
	}

	private record Country(String code, String name, long tripCount) {

		static Country of(Map<String, Object> json) {
			return new Country((String) json.get("code"), (String) json.get("name"),
					((Number) json.get("tripCount")).longValue());
		}
	}

	private record Expected(long trips, BigDecimal totalKm, BigDecimal carKm, BigDecimal planeKm,
			BigDecimal trainKm, BigDecimal otherKm, long places, List<Country> countries) {

		Expected(long trips, String totalKm, String carKm, String planeKm, String trainKm, String otherKm,
				long places, List<Country> countries) {
			this(trips, new BigDecimal(totalKm), new BigDecimal(carKm), new BigDecimal(planeKm),
					new BigDecimal(trainKm), new BigDecimal(otherKm), places, countries);
		}
	}
}
