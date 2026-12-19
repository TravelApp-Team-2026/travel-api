package pl.travelapi.routing.infrastructure;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.GreatCircle;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.routing.domain.TrainRouteProvider;
import pl.travelapi.shared.http.RequestSpacer;

/**
 * Train routes from Transitous (https://transitous.org), a public transport router that works on
 * timetables. It asks for the next train connections from each of the next seven days and stops at the
 * first usable one. The date of the trip is not used: timetables of past days are not available.
 * The saved line follows the trains and is joined to the two stops, so the map only has to be
 * approximate.
 * <p>
 * A day that Transitous does not answer is skipped, so one timeout does not hide a connection on a later
 * day. No connection on any answered day, and every day answered, gives {@link NoRailRouteException}.
 * When some day could not be answered and no usable connection was found, the result is empty and the
 * leg becomes a straight line. Coordinates of the stops are not logged.
 */
public class TransitousTrainRouteProvider implements TrainRouteProvider {

	private static final Logger log = LoggerFactory.getLogger(TransitousTrainRouteProvider.class);

	private static final String PLAN_PATH = "/api/v6/plan";

	private static final int SEARCH_DAYS = 7;

	private final RestClient restClient;
	private final RequestSpacer requestSpacer;
	private final Clock clock;
	private final long maxStationAccessSeconds;

	public TransitousTrainRouteProvider(RestClient.Builder builder, TransitousProperties properties,
			RequestSpacer requestSpacer, Clock clock) {
		this.restClient = builder
			.baseUrl(properties.baseUrl())
			.defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
			.build();
		this.requestSpacer = requestSpacer;
		this.clock = clock;
		this.maxStationAccessSeconds = properties.maxStationAccess().toSeconds();
	}

	@Override
	public Optional<Route> findRoute(GeoPoint from, GeoPoint to) {
		Instant day = firstSearchTime();
		boolean unanswered = false;
		boolean unusableShape = false;
		for (int i = 0; i < SEARCH_DAYS; i++) {
			Optional<TransitousPlanResponse> response = fetch(from, to, day.plus(Duration.ofDays(i)));
			if (response.isEmpty()) {
				unanswered = true;
				continue;
			}
			if (!response.get().hasConnection()) {
				continue;
			}
			Optional<Route> route = usableRoute(response.get());
			if (route.isPresent()) {
				return Optional.of(alongStops(route.get(), from, to));
			}
			unusableShape = true;
		}
		if (unusableShape) {
			log.warn("Transitous returned a connection without a usable train shape; using a straight line");
			return Optional.empty();
		}
		if (unanswered) {
			log.warn("Transitous did not answer every search day; using a straight line");
			return Optional.empty();
		}
		throw new NoRailRouteException();
	}

	/** Midnight UTC at the start of tomorrow, so the seven searches stay inside future timetables. */
	Instant firstSearchTime() {
		return LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
	}

	private Optional<Route> usableRoute(TransitousPlanResponse response) {
		try {
			return response.route();
		}
		catch (RuntimeException e) {
			log.warn("Transitous returned a train shape that could not be read; trying the next day");
			return Optional.empty();
		}
	}

	/**
	 * The train shape starts and ends at stations. The stops themselves are added at both ends, so the
	 * line on the map runs from one chosen place to the other.
	 */
	private static Route alongStops(Route rail, GeoPoint from, GeoPoint to) {
		List<GeoPoint> points = new ArrayList<>();
		points.add(from);
		for (GeoPoint point : rail.geometry()) {
			if (!points.getLast().equals(point)) {
				points.add(point);
			}
		}
		if (!points.getLast().equals(to)) {
			points.add(to);
		}
		double distanceKm = 0;
		for (int i = 1; i < points.size(); i++) {
			distanceKm += GreatCircle.distanceKm(points.get(i - 1), points.get(i));
		}
		return Route.of(points, distanceKm);
	}

	private Optional<TransitousPlanResponse> fetch(GeoPoint from, GeoPoint to, Instant time) {
		if (!waitForTurn()) {
			return Optional.empty();
		}
		try {
			TransitousPlanResponse response = restClient.get()
				.uri(uri -> uri.path(PLAN_PATH)
					.queryParam("fromPlace", "{fromLat},{fromLon}")
					.queryParam("toPlace", "{toLat},{toLon}")
					.queryParam("time", time.toString())
					.queryParam("timetableView", false)
					.queryParam("transitModes", "RAIL")
					.queryParam("maxPreTransitTime", maxStationAccessSeconds)
					.queryParam("maxPostTransitTime", maxStationAccessSeconds)
					.queryParam("detailedTransfers", false)
					.build(coordinate(from.latitude()), coordinate(from.longitude()),
							coordinate(to.latitude()), coordinate(to.longitude())))
				.retrieve()
				.body(TransitousPlanResponse.class);
			if (response == null) {
				log.warn("Transitous returned an empty response; trying the next day");
			}
			return Optional.ofNullable(response);
		}
		catch (RestClientResponseException e) {
			// The message of this exception contains the response body, which may repeat the coordinates.
			log.warn("Transitous answered {}; trying the next day", e.getStatusCode());
			return Optional.empty();
		}
		catch (RestClientException e) {
			log.warn("Transitous request failed ({}); trying the next day",
					e.getMostSpecificCause().getClass().getSimpleName());
			return Optional.empty();
		}
	}

	private boolean waitForTurn() {
		try {
			if (requestSpacer.acquire()) {
				return true;
			}
			log.warn("Transitous request skipped, too many requests are waiting; trying the next day");
			return false;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			log.warn("Interrupted while waiting to call Transitous; trying the next day");
			return false;
		}
	}

	/** Plain decimal notation: very small values must not be sent as, for example, 1.0E-5. */
	private static String coordinate(double degrees) {
		return BigDecimal.valueOf(degrees).toPlainString();
	}
}
