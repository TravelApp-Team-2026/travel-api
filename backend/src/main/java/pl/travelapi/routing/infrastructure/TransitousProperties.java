package pl.travelapi.routing.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Transitous settings ({@code app.routing.transitous.*}). Transitous is a free, community-run public
 * transport router (MOTIS) for open source, non-commercial projects; see https://transitous.org/api/.
 *
 * @param userAgent must name the application and give a contact, as the usage policy requires
 * @param maxStationAccess how long the way from a stop to the station (and from the station to the next
 *        stop) may take; stops are often city centres, so it is longer than the server default of 15 min
 * @param minRequestInterval minimal time between two requests, to stay light on the shared server
 * @param maxQueueWait how long a request may wait for its turn before the leg becomes a straight line
 */
@ConfigurationProperties("app.routing.transitous")
public record TransitousProperties(
		String baseUrl,
		String userAgent,
		Duration maxStationAccess,
		Duration minRequestInterval,
		Duration maxQueueWait,
		Duration connectTimeout,
		Duration readTimeout) {

	public TransitousProperties {
		requireText(baseUrl, "base-url");
		requireText(userAgent, "user-agent");
		requirePositive(maxStationAccess, "max-station-access");
		requirePositive(minRequestInterval, "min-request-interval");
		requirePositive(maxQueueWait, "max-queue-wait");
		requirePositive(connectTimeout, "connect-timeout");
		requirePositive(readTimeout, "read-timeout");
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("app.routing.transitous." + name + " must be set.");
		}
	}

	private static void requirePositive(Duration value, String name) {
		if (value == null || !value.isPositive()) {
			throw new IllegalStateException("app.routing.transitous." + name + " must be positive.");
		}
	}
}
