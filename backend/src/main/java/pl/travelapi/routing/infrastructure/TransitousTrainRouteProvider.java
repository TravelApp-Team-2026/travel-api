package pl.travelapi.routing.infrastructure;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.routing.domain.TrainRouteProvider;
import pl.travelapi.shared.http.RequestSpacer;

/**
 * Train routes from Transitous (https://transitous.org), a public transport router that works on
 * timetables. It is asked for a train connection between the two stops on an ordinary weekday in the near
 * future, not on the date of the trip: timetables of past days are not available. The route is the shape
 * of the trains of the connection with the fewest transfers.
 * <p>
 * No connection on two weekdays a week apart gives {@link NoRailRouteException}. Every failure of the
 * service (not reachable, timeout, error answer, too many waiting requests) gives an empty result, so the
 * leg becomes a straight line. Coordinates of the stops are not logged.
 */
public class TransitousTrainRouteProvider implements TrainRouteProvider {

	private static final Logger log = LoggerFactory.getLogger(TransitousTrainRouteProvider.class);

	private static final String PLAN_PATH = "/api/v6/plan";

	/** Middle of the week: fewer holidays and special timetables than on Mondays and Fridays. */
	private static final Set<DayOfWeek> SEARCH_DAYS = Set.of(DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
			DayOfWeek.THURSDAY);

	/** In UTC: morning in Europe and Africa, afternoon in Asia, night in the Americas. */
	private static final LocalTime SEARCH_TIME = LocalTime.of(9, 0);

	private static final int SEARCH_ATTEMPTS = 2;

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
		Instant time = firstSearchTime();
		for (int attempt = 0; attempt < SEARCH_ATTEMPTS; attempt++) {
			Optional<TransitousPlanResponse> response = fetch(from, to, time);
			if (response.isEmpty()) {
				return Optional.empty();
			}
			if (response.get().hasConnection()) {
				Optional<Route> route = response.get().route();
				if (route.isEmpty()) {
					log.warn("Transitous returned a connection without a usable train shape; using a straight line");
				}
				return route;
			}
			time = time.plus(Duration.ofDays(7));
		}
		throw new NoRailRouteException();
	}

	/** 09:00 UTC on the first Tuesday, Wednesday or Thursday after today. */
	Instant firstSearchTime() {
		LocalDate day = LocalDate.now(clock.withZone(ZoneOffset.UTC)).plusDays(1);
		while (!SEARCH_DAYS.contains(day.getDayOfWeek())) {
			day = day.plusDays(1);
		}
		return day.atTime(SEARCH_TIME).toInstant(ZoneOffset.UTC);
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
					.queryParam("transitModes", "RAIL")
					.queryParam("maxPreTransitTime", maxStationAccessSeconds)
					.queryParam("maxPostTransitTime", maxStationAccessSeconds)
					.queryParam("detailedTransfers", false)
					.build(coordinate(from.latitude()), coordinate(from.longitude()),
							coordinate(to.latitude()), coordinate(to.longitude())))
				.retrieve()
				.body(TransitousPlanResponse.class);
			if (response == null) {
				log.warn("Transitous returned an empty response; using a straight line");
			}
			return Optional.ofNullable(response);
		}
		catch (RestClientResponseException e) {
			// The message of this exception contains the response body, which may repeat the coordinates.
			log.warn("Transitous answered {}; using a straight line", e.getStatusCode());
			return Optional.empty();
		}
		catch (RestClientException e) {
			log.warn("Transitous request failed ({}); using a straight line",
					e.getMostSpecificCause().getClass().getSimpleName());
			return Optional.empty();
		}
	}

	private boolean waitForTurn() {
		try {
			if (requestSpacer.acquire()) {
				return true;
			}
			log.warn("Transitous request skipped, too many requests are waiting; using a straight line");
			return false;
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			log.warn("Interrupted while waiting to call Transitous; using a straight line");
			return false;
		}
	}

	/** Plain decimal notation: very small values must not be sent as, for example, 1.0E-5. */
	private static String coordinate(double degrees) {
		return BigDecimal.valueOf(degrees).toPlainString();
	}
}
