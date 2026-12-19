package pl.travelapi.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import pl.travelapi.routing.application.CarRouteStrategy;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRoadRouteException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.shared.http.RequestSpacer;

/** A car leg from the OSRM HTTP response to the route saved with the trip, including the fallback. */
class OsrmCarRouteFallbackTest {

	private static final String BASE_URL = "https://osrm.test";

	private static final GeoPoint WARSAW = new GeoPoint(52.2297, 21.0122);
	private static final GeoPoint KRAKOW = new GeoPoint(50.0647, 19.9450);

	/** Great-circle distance Warsaw - Krakow, see {@code GreatCircleTest.shouldMatchReferenceDistances}. */
	private static final double STRAIGHT_LINE_KM = 252;

	private MockRestServiceServer server;
	private CarRouteStrategy strategy;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		OsrmProperties properties = new OsrmProperties(BASE_URL, "TravelApi/test", Duration.ZERO, Duration.ZERO,
				10_000);
		RequestSpacer noWaiting = new RequestSpacer(Duration.ZERO, Duration.ZERO, () -> 0L, nanos -> { });
		strategy = new CarRouteStrategy(new OsrmCarRouteProvider(builder, properties, noWaiting));
	}

	private void osrmRespondsWith(ResponseCreator response) {
		server.expect(requestTo(startsWith(BASE_URL + "/route/v1/driving/"))).andRespond(response);
	}

	@Test
	void shouldUseRoadRouteFromOsrm() {
		osrmRespondsWith(withSuccess("""
				{"code":"Ok",
				 "routes":[{"distance":293414.6,
				   "geometry":{"coordinates":[[21.0122,52.2297],[20.6,51.4],[19.945,50.0647]]}}],
				 "waypoints":[{"distance":3.1},{"distance":7.4}]}
				""", MediaType.APPLICATION_JSON));

		Route route = strategy.calculate(WARSAW, KRAKOW);

		assertThat(route.distanceKm()).isEqualTo(new BigDecimal("293.41"));
		assertThat(route.geometry()).containsExactly(WARSAW, new GeoPoint(51.4, 20.6), KRAKOW);
		server.verify();
	}

	@Test
	void shouldFallBackToStraightLineOnTimeout() {
		osrmRespondsWith(request -> {
			throw new SocketTimeoutException("Read timed out");
		});

		assertStraightLine(strategy.calculate(WARSAW, KRAKOW));
		server.verify();
	}

	@Test
	void shouldRejectTheLegWhenOsrmFindsNoRoute() {
		osrmRespondsWith(withBadRequest()
			.contentType(MediaType.APPLICATION_JSON)
			.body("{\"code\":\"NoRoute\",\"message\":\"Impossible route between points\"}"));

		assertThatThrownBy(() -> strategy.calculate(WARSAW, KRAKOW)).isInstanceOf(NoRoadRouteException.class);
		server.verify();
	}

	private static void assertStraightLine(Route route) {
		assertThat(route.geometry()).isEqualTo(List.of(WARSAW, KRAKOW));
		assertThat(route.distanceKm().doubleValue()).isCloseTo(STRAIGHT_LINE_KM, within(1.0));
	}
}
