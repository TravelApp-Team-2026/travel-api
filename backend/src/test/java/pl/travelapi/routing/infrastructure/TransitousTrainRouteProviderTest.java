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

	/** Friday evening: the first search day is Saturday. */
	private static final Instant NOW = Instant.parse("2026-12-18T19:00:00Z");

	private static final String FIRST_DAY = "2026-12-19T00:00:00Z";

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
			.andExpect(queryParam("time", FIRST_DAY))
			.andExpect(queryParam("timetableView", "false"))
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
		expectPlanAt(FIRST_DAY)
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(KRAKOW, WARSAW);

		// The direct train, listed second, wins over the connection with a transfer in Zawiercie.
		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.geometry()).hasSize(15);
			// The chosen stops are added, so the line runs from Kraków to Warszawa.
			assertThat(found.geometry().getFirst()).isEqualTo(KRAKOW);
			assertThat(found.geometry().get(1)).isEqualTo(new GeoPoint(50.06843, 19.948338));
			assertThat(found.geometry().getLast()).isEqualTo(WARSAW);
			assertThat(found.distanceKm()).isGreaterThan(new BigDecimal("274.32"));
		});
	}

	@Test
	void shouldUseAnotherConnectionWhenTheOneWithFewestTransfersHasNoShape() {
		String directWithoutShape = json("krakow-warszawa.json").replace(
				"{{|n~Acrp`e@ie{Aae{DcjtIxfR}xoGvhwAciwCyhP{pzf@wwsDqs`S{jePq}wLmrpAe`}K_nhAyqjHm}rCgloEiybSo}iAk~bG}vp@ctvB",
				"");
		expectPlanAt(FIRST_DAY).andRespond(withSuccess(directWithoutShape, MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(KRAKOW, WARSAW);

		// The direct train has no shape, so the connection with a transfer in Zawiercie is used.
		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.geometry()).hasSize(20);
			assertThat(found.geometry().get(1)).isEqualTo(new GeoPoint(50.068417, 19.947433));
		});
	}

	@Test
	void shouldJoinTheTrainsOfAConnectionWithATransfer() {
		String onlyWithTransfer = json("krakow-warszawa.json").replace("\"transfers\": 0", "\"transfers\": 5");
		expectPlanAt(FIRST_DAY).andRespond(withSuccess(onlyWithTransfer, MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(KRAKOW, WARSAW);

		// 8 points of the regional train to Zawiercie and 10 of the express from there, plus the two stops.
		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.geometry()).hasSize(20);
			assertThat(found.geometry().getFirst()).isEqualTo(KRAKOW);
			assertThat(found.geometry().get(1)).isEqualTo(new GeoPoint(50.068417, 19.947433));
			assertThat(found.geometry().getLast()).isEqualTo(WARSAW);
			assertThat(found.distanceKm()).isGreaterThan(new BigDecimal("322.75"));
		});
	}

	@Test
	void shouldTryTheNextDayWhenThereIsNoConnection() {
		expectPlanAt(FIRST_DAY)
			.andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));
		expectPlanAt("2026-12-20T00:00:00Z")
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isPresent();
		server.verify();
	}

	@Test
	void shouldThrowAndNotLogCoordinatesWhenThereIsNoConnectionInTheWeek(CapturedOutput output) {
		for (int day = 0; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString())
				.andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));
		}

		assertThatThrownBy(() -> provider.findRoute(KRAKOW, WARSAW)).isInstanceOf(NoRailRouteException.class);
		assertThat(output).doesNotContain("50.06");
		server.verify();
	}

	@Test
	void shouldKeepLookingWhenOneDayDoesNotAnswer() {
		expectPlanAt(FIRST_DAY).andRespond(withServerError());
		expectPlanAt("2026-12-20T00:00:00Z")
			.andRespond(withSuccess(json("krakow-warszawa.json"), MediaType.APPLICATION_JSON));

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isPresent();
		server.verify();
	}

	@Test
	void shouldReturnEmptyWhenServerFails(CapturedOutput output) {
		for (int day = 0; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString()).andRespond(withServerError());
		}

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		assertThat(output).contains("using a straight line");
		server.verify();
	}

	@Test
	void shouldReturnEmptyWhenTooManyRequests() {
		for (int day = 0; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString())
				.andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
		}

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		server.verify();
	}

	@Test
	void shouldReturnEmptyOnTimeout() {
		for (int day = 0; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString()).andRespond(request -> {
				throw new SocketTimeoutException("Read timed out");
			});
		}

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		server.verify();
	}

	@Test
	void shouldNotRejectTheTripWhenADayWithoutConnectionIsFollowedByAFailedDay() {
		expectPlanAt(FIRST_DAY).andRespond(withSuccess(json("no-connection.json"), MediaType.APPLICATION_JSON));
		for (int day = 1; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString()).andRespond(withServerError());
		}

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		server.verify();
	}

	@Test
	void shouldReturnEmptyWhenConnectionHasNoTrainShape() {
		String withoutShapes = json("krakow-warszawa.json").replaceAll("\"points\": \"[^\"]*\"", "\"points\": \"\"");
		for (int day = 0; day < 7; day++) {
			expectPlanAt(Instant.parse(FIRST_DAY).plusSeconds(day * 86_400L).toString())
				.andRespond(withSuccess(withoutShapes, MediaType.APPLICATION_JSON));
		}

		assertThat(provider.findRoute(KRAKOW, WARSAW)).isEmpty();
		server.verify();
	}

	@Test
	void shouldSearchFromTheStartOfTomorrow() {
		assertThat(provider(RestClient.builder(), Instant.parse("2026-12-16T23:59:00Z")).firstSearchTime())
			.isEqualTo(Instant.parse("2026-12-17T00:00:00Z"));
		assertThat(provider(RestClient.builder(), Instant.parse("2026-12-18T19:00:00Z")).firstSearchTime())
			.isEqualTo(Instant.parse("2026-12-19T00:00:00Z"));
	}
}
