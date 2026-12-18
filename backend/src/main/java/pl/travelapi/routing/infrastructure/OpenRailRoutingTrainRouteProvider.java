package pl.travelapi.routing.infrastructure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.routing.domain.TrainRouteProvider;

/**
 * Train routes from an OpenRailRouting server. When the server answers that there is no way along the tracks
 * (a stop far from any track, or tracks that are not connected), {@link NoRailRouteException} is thrown, so the
 * leg is not saved as a straight line. Every other failure (server not running, timeout, other errors) gives an
 * empty result. Coordinates of the stops are not logged.
 */
public class OpenRailRoutingTrainRouteProvider implements TrainRouteProvider {

	private static final Logger log = LoggerFactory.getLogger(OpenRailRoutingTrainRouteProvider.class);

	private static final String ROUTE_PATH = "/route";

	/** Exceptions of GraphHopper, the engine of OpenRailRouting, named in the body of a 400 answer. */
	private static final List<String> NO_ROUTE_ERRORS = List.of("PointNotFoundException", "ConnectionNotFoundException");

	private final RestClient restClient;
	private final String profile;

	public OpenRailRoutingTrainRouteProvider(RestClient.Builder builder, OpenRailRoutingProperties properties) {
		this.restClient = builder
			.baseUrl(properties.baseUrl())
			.defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
			.build();
		this.profile = properties.profile();
	}

	@Override
	public Optional<Route> findRoute(GeoPoint from, GeoPoint to) {
		return fetch(from, to).flatMap(this::toUsableRoute);
	}

	// The server takes latitude before longitude, but returns longitude first.
	private Optional<OpenRailRoutingResponse> fetch(GeoPoint from, GeoPoint to) {
		try {
			OpenRailRoutingResponse response = restClient.get()
				.uri(uri -> uri.path(ROUTE_PATH)
					.queryParam("point", "{fromLat},{fromLon}")
					.queryParam("point", "{toLat},{toLon}")
					.queryParam("profile", "{profile}")
					.queryParam("points_encoded", false)
					.queryParam("instructions", false)
					.build(coordinate(from.latitude()), coordinate(from.longitude()),
							coordinate(to.latitude()), coordinate(to.longitude()), profile))
				.retrieve()
				.body(OpenRailRoutingResponse.class);
			if (response == null) {
				log.warn("OpenRailRouting returned an empty response; using a straight line");
			}
			return Optional.ofNullable(response);
		}
		catch (RestClientResponseException e) {
			if (isNoRoute(e)) {
				throw new NoRailRouteException();
			}
			// The message of this exception contains the response body, which repeats the coordinates.
			log.warn("OpenRailRouting answered {}; using a straight line", e.getStatusCode());
			return Optional.empty();
		}
		catch (RestClientException e) {
			log.warn("OpenRailRouting request failed ({}); using a straight line",
					e.getMostSpecificCause().getClass().getSimpleName());
			return Optional.empty();
		}
	}

	private Optional<Route> toUsableRoute(OpenRailRoutingResponse response) {
		Optional<Route> route = response.route();
		if (route.isEmpty()) {
			log.warn("OpenRailRouting returned no usable route; using a straight line");
		}
		return route;
	}

	private static boolean isNoRoute(RestClientResponseException e) {
		if (e.getStatusCode().value() != HttpStatus.BAD_REQUEST.value()) {
			return false;
		}
		String body = e.getResponseBodyAsString();
		return NO_ROUTE_ERRORS.stream().anyMatch(body::contains);
	}

	/** Plain decimal notation: very small values must not be sent as, for example, 1.0E-5. */
	private static String coordinate(double degrees) {
		return BigDecimal.valueOf(degrees).toPlainString();
	}
}
