package pl.travelapi.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.Route;

@ExtendWith(OutputCaptureExtension.class)
class OpenRailRoutingTrainRouteProviderTest {

	private static final String BASE_URL = "http://rail.test";
	private static final String USER_AGENT = "TravelApi/test (+https://example.test)";
	private static final String PROFILE = "all_tracks_1435";

	private static final GeoPoint WROCLAW = new GeoPoint(51.1079, 17.0385);
	private static final GeoPoint BERLIN = new GeoPoint(52.52, 13.405);

	// Longitude comes first. The unknown fields check that the rest of a real response is ignored.
	private static final String ROUTE_JSON = """
			{"info":{"took":3},
			 "paths":[{"distance":345678.9,"time":12345,"points_encoded":false,
			   "points":{"type":"LineString",
			     "coordinates":[[17.0385,51.1079],[15.2,51.9],[13.405,52.52]]}}]}
			""";

	private MockRestServiceServer server;
	private OpenRailRoutingTrainRouteProvider provider;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		provider = new OpenRailRoutingTrainRouteProvider(builder, properties(BASE_URL, Duration.ofSeconds(5)));
	}

	private static OpenRailRoutingProperties properties(String baseUrl, Duration readTimeout) {
		return new OpenRailRoutingProperties(baseUrl, USER_AGENT, PROFILE, Duration.ofMillis(500), readTimeout);
	}

	/** A provider with the real HTTP client and timeouts, for a local address. */
	private static OpenRailRoutingTrainRouteProvider realClientProvider(int port, Duration readTimeout) {
		OpenRailRoutingProperties properties = properties("http://127.0.0.1:" + port, readTimeout);
		RestClient.Builder builder = RestClient.builder().requestFactory(RoutingConfig.requestFactory(properties));
		return new OpenRailRoutingTrainRouteProvider(builder, properties);
	}

	private void respondWith(ResponseCreator response) {
		server.expect(requestTo(startsWith(BASE_URL + "/route?"))).andRespond(response);
	}

	@Test
	void shouldSendIdentifiedRequestWithLatitudeFirst() {
		server.expect(requestTo(BASE_URL + "/route?point=51.1079,17.0385&point=52.52,13.405"
				+ "&profile=all_tracks_1435&points_encoded=false&instructions=false"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
			.andRespond(withSuccess(ROUTE_JSON, MediaType.APPLICATION_JSON));

		provider.findRoute(WROCLAW, BERLIN);

		server.verify();
	}

	@Test
	void shouldSwapCoordinatesAndConvertMetresToKilometres() {
		respondWith(withSuccess(ROUTE_JSON, MediaType.APPLICATION_JSON));

		Optional<Route> route = provider.findRoute(WROCLAW, BERLIN);

		assertThat(route).hasValueSatisfying(found -> {
			assertThat(found.distanceKm()).isEqualTo(new BigDecimal("345.68"));
			assertThat(found.geometry()).containsExactly(WROCLAW, new GeoPoint(51.9, 15.2), BERLIN);
		});
	}

	@Test
	void shouldThrowAndNotLogCoordinatesWhenPointIsFarFromTracks(CapturedOutput output) {
		respondWith(withBadRequest()
			.contentType(MediaType.APPLICATION_JSON)
			.body("""
					{"message":"Cannot find point 1: 52.52,13.405",
					 "hints":[{"details":"com.graphhopper.util.exceptions.PointNotFoundException",
					   "point_index":1}]}
					"""));

		assertThatThrownBy(() -> provider.findRoute(WROCLAW, BERLIN)).isInstanceOf(NoRailRouteException.class);
		assertThat(output).doesNotContain("52.52");
	}

	@Test
	void shouldThrowWhenTracksAreNotConnected() {
		respondWith(withBadRequest()
			.contentType(MediaType.APPLICATION_JSON)
			.body("""
					{"message":"Connection between locations not found",
					 "hints":[{"details":"com.graphhopper.util.exceptions.ConnectionNotFoundException"}]}
					"""));

		assertThatThrownBy(() -> provider.findRoute(WROCLAW, BERLIN)).isInstanceOf(NoRailRouteException.class);
	}

	@Test
	void shouldReturnEmptyOnOtherBadRequest(CapturedOutput output) {
		respondWith(withBadRequest()
			.contentType(MediaType.APPLICATION_JSON)
			.body("""
					{"message":"The requested profile 'all_tracks_1435' does not exist"}
					"""));

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
		assertThat(output).contains("using a straight line");
	}

	@Test
	void shouldReturnEmptyWhenServerFails() {
		respondWith(withServerError());

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
	}

	@Test
	void shouldReturnEmptyOnTimeout() {
		respondWith(request -> {
			throw new SocketTimeoutException("Read timed out");
		});

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
	}

	@Test
	void shouldReturnEmptyWhenConnectionIsRefused() {
		respondWith(request -> {
			throw new ConnectException("Connection refused");
		});

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
	}

	@Test
	void shouldReturnEmptyWhenNothingListensOnThePort() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			closedPort = socket.getLocalPort();
		}

		assertThat(realClientProvider(closedPort, Duration.ofSeconds(5)).findRoute(WROCLAW, BERLIN)).isEmpty();
	}

	// The socket accepts the connection but never answers, so only the read timeout ends the request.
	@Test
	void shouldGiveUpWhenServerDoesNotAnswer() throws IOException {
		try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			long start = System.nanoTime();

			Optional<Route> route = realClientProvider(silent.getLocalPort(), Duration.ofMillis(300))
				.findRoute(WROCLAW, BERLIN);

			assertThat(route).isEmpty();
			assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"",
			"{broken",
			"{}",
			"{\"paths\":[]}",
			"{\"paths\":[null]}",
			"{\"paths\":[{\"distance\":1.0}]}",
			"{\"paths\":[{\"points\":{\"coordinates\":[[17.0,51.0],[13.0,52.0]]}}]}",
			"{\"paths\":[{\"distance\":1.0,\"points\":{\"coordinates\":[[17.0,51.0]]}}]}",
			"{\"paths\":[{\"distance\":1.0,\"points\":{\"coordinates\":[[17.0],[13.0]]}}]}"
	})
	void shouldReturnEmptyForUnusableResponse(String body) {
		respondWith(withSuccess(body, MediaType.APPLICATION_JSON));

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
	}

	@Test
	void shouldReturnEmptyWhenResponseIsNotJson() {
		respondWith(withSuccess("<html>busy</html>", MediaType.TEXT_HTML));

		assertThat(provider.findRoute(WROCLAW, BERLIN)).isEmpty();
	}
}
