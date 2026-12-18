package pl.travelapi.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.shared.http.RequestSpacer;

@ExtendWith(OutputCaptureExtension.class)
class TransitousTrainRouteProviderTest {

	private static final String BASE_URL = "http://transitous.test";
	private static final String USER_AGENT = "TravelApi/test (+https://example.test)";

	// The stops of a real trip; the answer below is a real answer of Transitous for them, with fewer points.
	private static final GeoPoint KRAKOW = new GeoPoint(50.0619474, 19.9368564);
	private static final GeoPoint WARSAW = new GeoPoint(52.2333742, 21.0711489);

	/** Friday evening: the first search day is the next Tuesday. */
	private static final Instant NOW = Instant.parse("2026-12-18T19:00:00Z");

	private MockRestServiceServer server;
	private TransitousTrainRouteProvider provider;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		provider = provider(builder, NOW);
	}

	private static TransitousTrainRouteProvider provider(RestClient.Builder builder, Instant now) {
		TransitousProperties properties = new TransitousProperties(BASE_URL, USER_AGENT, Duration.ofMinutes(60),
				Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofSeconds(3), Duration.ofSeconds(15));
		RequestSpacer noWaiting = new RequestSpacer(Duration.ZERO, Duration.ZERO, () -> 0L, nanos -> { });
		return new TransitousTrainRouteProvider(builder, properties, noWaiting, Clock.fixed(now, ZoneOffset.UTC));
	}

	private ResponseActions expectPlanAt(String time) {
		return server.expect(requestTo(startsWith(BASE_URL + "/api/v6/plan?")))
			.andExpect(queryParam("time", time));
	}

	private static String json(String name) {
		try (InputStream in = TransitousTrainRouteProviderTest.class.getResourceAsStream("/transitous/" + name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Test
	void shouldAskForTrainsOnTheNextMidweekDayWithLatitudeFirst() {
		server.expect(requestTo(startsWith(BASE_URL + "/api/v6/plan?")))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
			.andExpect(queryParam("fromPlace", "50.0619474,19.9368564"))
			.andExpect(queryParam("toPlace", "52.2333742,21.0711489"))
			.andExpect(queryParam("time", "2026-12-22T09:00:00Z"))
			.andExpect(queryParam("transitModes", "RAIL"))
			.andExpect(queryParam("maxPreTransitTime", "3600"))
			.andExpect(queryParam("maxPostTransitTime", "3600"))
			.andExpect(queryParam("detailedTransfers", "false"))
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		provider.findRoute(KRAKOW, WARSAW);

		server.verify();
	}

	@Test
	void shouldTakeTheTrainShapeOfTheConnectionWithFewestTransfers() {
		expectPlanAt("2026-12-22T09:00:00Z")
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(KRAKOW, WARSAW);

		// The direct train, listed second, wins over the connection with a transfer in Zawiercie.
		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.geometry()).hasSize(13);
			// Walking to and from the stations is left out: the line starts and ends at the stations.
			assertThat(found.geometry().getFirst()).isEqualTo(new GeoPoint(50.06843, 19.948338));
			assertThat(found.geometry().getLast()).isEqualTo(new GeoPoint(52.251377, 21.051996));
			assertThat(found.distanceKm()).isEqualTo(new BigDecimal("274.32"));
		});
	}

	@Test
	void shouldJoinTheTrainsOfAConnectionWithATransfer() {
		String onlyWithTransfer = json("krakow-warszawa.json").replace("\"transfers\": 0", "\"transfers\": 5");
		expectPlanAt("2026-12-22T09:00:00Z").andRespond(withSuccess(onlyWithTransfer, MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(KRAKOW, WARSAW);

		// 8 points of the regional train to Zawiercie and 10 of the express from there.
		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.geometry()).hasSize(18);
			assertThat(found.geometry().getFirst()).isEqualTo(new GeoPoint(50.068417, 19.947433));
			assertThat(found.geometry().getLast()).isEqualTo(new GeoPoint(52.251377, 21.051996));
			assertThat(found.distanceKm()).isEqualTo(new BigDecimal("322.75"));
		});
	}

	@Test
	void shouldTryAWeekLaterWhenThereIsNoConnection() {
		expectPlanAt("2026-12-22T09:00:00Z")
			.andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));
		expectPlanAt("2026-12-29T09:00:00Z")
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isPresent();
		server.verify();
	}

	@Test
	void shouldThrowAndNotLogCoordinatesWhenThereIsNoConnectionOnBothDays(CapturedOutput output) {
		expectPlanAt("2026-12-22T09:00:00Z")
			.andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));
		expectPlanAt("2026-12-29T09:00:00Z")
			.andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> provider.findRoute(KRAKOW, WARSAW)).isInstanceOf(NoRailRouteException.class);
		assertThat(output).doesNotContain("50.06");
	}

	@Test
	void shouldReturnEmptyWhenServerFails(CapturedOutput output) {
		expectPlanAt("2026-12-22T09:00:00Z").andRespond(withServerError());

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		assertThat(output).contains("using a straight line");
	}

	@Test
	void shouldReturnEmptyWhenTooManyRequests() {
		expectPlanAt("2026-12-22T09:00:00Z").andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
	}

	@Test
	void shouldReturnEmptyOnTimeout() {
		expectPlanAt("2026-12-22T09:00:00Z").andRespond(request -> {
			throw new SocketTimeoutException("Read timed out");
		});

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
	}

	@Test
	void shouldReturnEmptyWhenConnectionHasNoTrainShape() {
		String withoutShapes = json("krakow-warszawa.json").replaceAll("\"points\": \"[^\"]*\"", "\"points\": \"\"");
		expectPlanAt("2026-12-22T09:00:00Z").andRespond(withSuccess(withoutShapes, MediaType.APPLICATION_JSON));

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
	}

	@Test
	void shouldSearchOnTheNextTuesdayWednesdayOrThursday() {
		assertThat(provider(RestClient.builder(), Instant.parse("2026-12-16T23:59:00Z")).firstSearchTime())
			.isEqualTo(Instant.parse("2026-12-17T09:00:00Z"));
		assertThat(provider(RestClient.builder(), Instant.parse("2026-12-17T08:00:00Z")).firstSearchTime())
			.isEqualTo(Instant.parse("2026-12-22T09:00:00Z"));
		assertThat(provider(RestClient.builder(), Instant.parse("2026-12-21T12:00:00Z")).firstSearchTime())
			.isEqualTo(Instant.parse("2026-12-22T09:00:00Z"));
	}
}
