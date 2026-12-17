package pl.travelapi.trip.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.support.IntegrationTest;
import pl.travelapi.support.StubCarRouteProvider;
import pl.travelapi.support.StubTrainRouteProvider;
import pl.travelapi.trip.infrastructure.TripRepository;
import pl.travelapi.user.infrastructure.UserRepository;

/** A saved trip that uses several transport modes: distance of every leg and the total. */
@IntegrationTest
class TripMixedModeIntegrationTest {

	private static final String TRIPS_URL = "/api/v1/trips";

	private static final GeoPoint KRAKOW = new GeoPoint(50.06, 19.94);
	private static final GeoPoint BERLIN = new GeoPoint(52.52, 13.40);
	private static final GeoPoint PARIS = new GeoPoint(48.86, 2.35);
	private static final GeoPoint WARSAW = new GeoPoint(52.23, 21.01);

	/** Road route Krakow - Berlin returned by the routing stub in place of OSRM. */
	private static final Route ROAD_KRAKOW_BERLIN =
			Route.of(List.of(KRAKOW, new GeoPoint(51.11, 17.03), BERLIN), 574.32);

	/** Railway route Krakow - Berlin returned by the routing stub in place of OpenRailRouting. */
	private static final Route RAIL_KRAKOW_BERLIN =
			Route.of(List.of(KRAKOW, new GeoPoint(51.76, 19.46), BERLIN), 601.45);

	/*
	 * Great-circle distances (sphere with the mean Earth radius 6371.0088 km), computed independently with
	 * the spherical Vincenty formula: Berlin - Paris 877.091 km, Paris - Warsaw 1366.409 km. Saved with
	 * 2 decimal places.
	 */
	private static final BigDecimal FLIGHT_BERLIN_PARIS_KM = new BigDecimal("877.09");
	private static final BigDecimal TRAIN_PARIS_WARSAW_KM = new BigDecimal("1366.41");
	private static final BigDecimal TOTAL_KM = new BigDecimal("2817.82");

	private final MockMvc mockMvc;
	private final TripRepository tripRepository;
	private final UserRepository userRepository;
	private final StubCarRouteProvider carRoutes;
	private final StubTrainRouteProvider trainRoutes;

	private String bearer;

	@Autowired
	TripMixedModeIntegrationTest(MockMvc mockMvc, TripRepository tripRepository, UserRepository userRepository,
			StubCarRouteProvider carRoutes, StubTrainRouteProvider trainRoutes) {
		this.mockMvc = mockMvc;
		this.tripRepository = tripRepository;
		this.userRepository = userRepository;
		this.carRoutes = carRoutes;
		this.trainRoutes = trainRoutes;
	}

	@BeforeEach
	void setUp() throws Exception {
		bearer = "Bearer " + registerAndLogIn("marek-mixed@example.com");
	}

	@AfterEach
	void cleanUp() {
		carRoutes.reset();
		trainRoutes.reset();
		tripRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void shouldSaveDistanceOfEveryLegAndTheirSumForCarPlaneAndTrain() throws Exception {
		carRoutes.willReturn(KRAKOW, BERLIN, ROAD_KRAKOW_BERLIN);

		String created = mockMvc.perform(post(TRIPS_URL).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content(tripBody(List.of(KRAKOW, BERLIN, PARIS, WARSAW), List.of("CAR", "PLANE", "TRAIN"))))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(decimalAt(created, "$.totalDistanceKm")).isEqualByComparingTo(TOTAL_KM);
		long id = ((Number) JsonPath.read(created, "$.id")).longValue();

		String details = mockMvc.perform(get(TRIPS_URL + "/" + id).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.segments.length()").value(3))
			.andExpect(jsonPath("$.segments[0].transportMode").value("CAR"))
			.andExpect(jsonPath("$.segments[0].geometry.length()").value(3))
			.andExpect(jsonPath("$.segments[0].geometry[1].latitude").value(51.11))
			.andExpect(jsonPath("$.segments[0].geometry[1].longitude").value(17.03))
			.andExpect(jsonPath("$.segments[1].transportMode").value("PLANE"))
			// 877 km: one arc point per 100 km, so 9 pieces and 10 points.
			.andExpect(jsonPath("$.segments[1].geometry.length()").value(10))
			.andExpect(jsonPath("$.segments[2].transportMode").value("TRAIN"))
			.andExpect(jsonPath("$.segments[2].geometry.length()").value(2))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(decimalAt(details, "$.segments[0].distanceKm")).isEqualByComparingTo(ROAD_KRAKOW_BERLIN.distanceKm());
		assertThat(decimalAt(details, "$.segments[1].distanceKm")).isEqualByComparingTo(FLIGHT_BERLIN_PARIS_KM);
		assertThat(decimalAt(details, "$.segments[2].distanceKm")).isEqualByComparingTo(TRAIN_PARIS_WARSAW_KM);
		assertThat(decimalAt(details, "$.totalDistanceKm")).isEqualByComparingTo(TOTAL_KM);

		String list = mockMvc.perform(get(TRIPS_URL).header(HttpHeaders.AUTHORIZATION, bearer))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(decimalAt(list, "$[0].totalDistanceKm")).isEqualByComparingTo(TOTAL_KM);
	}

	@Test
	void shouldUseStraightLineForCarLegWithoutRoadRoute() throws Exception {
		String created = mockMvc.perform(post(TRIPS_URL).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content(tripBody(List.of(PARIS, WARSAW, BERLIN), List.of("CAR", "TRAIN"))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.segments[0].geometry.length()").value(2))
			.andReturn()
			.getResponse()
			.getContentAsString();

		// Without a road route the car leg has the same distance as the train on the same stops.
		assertThat(decimalAt(created, "$.segments[0].distanceKm")).isEqualByComparingTo(TRAIN_PARIS_WARSAW_KM);
		assertThat(decimalAt(created, "$.totalDistanceKm")).isEqualByComparingTo(
				decimalAt(created, "$.segments[0].distanceKm").add(decimalAt(created, "$.segments[1].distanceKm")));
	}

	@Test
	void shouldSaveRailwayRouteOfTrainLeg() throws Exception {
		trainRoutes.willReturn(KRAKOW, BERLIN, RAIL_KRAKOW_BERLIN);

		String created = mockMvc.perform(post(TRIPS_URL).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content(tripBody(List.of(KRAKOW, BERLIN), List.of("TRAIN"))))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.segments[0].geometry.length()").value(3))
			.andExpect(jsonPath("$.segments[0].geometry[1].latitude").value(51.76))
			.andExpect(jsonPath("$.segments[0].geometry[1].longitude").value(19.46))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(decimalAt(created, "$.segments[0].distanceKm")).isEqualByComparingTo(RAIL_KRAKOW_BERLIN.distanceKm());
		assertThat(decimalAt(created, "$.totalDistanceKm")).isEqualByComparingTo(RAIL_KRAKOW_BERLIN.distanceKm());
	}

	private static BigDecimal decimalAt(String json, String path) {
		Number value = JsonPath.read(json, path);
		return new BigDecimal(value.toString());
	}

	private String registerAndLogIn(String email) throws Exception {
		mockMvc.perform(post("/api/v1/auth/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"secret-password\",\"displayName\":\"Marek\"}"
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

	private static String tripBody(List<GeoPoint> stops, List<String> modes) {
		String waypoints = String.join(",", stops.stream()
			.map(stop -> "{\"placeName\":\"Stop\",\"latitude\":%s,\"longitude\":%s,\"countryCode\":\"PL\",\"countryName\":\"Polska\"}"
				.formatted(stop.latitude(), stop.longitude()))
			.toList());
		String segments = String.join(",", modes.stream()
			.map(mode -> "{\"transportMode\":\"" + mode + "\"}")
			.toList());
		return "{\"title\":\"Mieszana\",\"startDate\":\"2026-05-01\",\"waypoints\":[%s],\"segments\":[%s]}"
			.formatted(waypoints, segments);
	}
}
