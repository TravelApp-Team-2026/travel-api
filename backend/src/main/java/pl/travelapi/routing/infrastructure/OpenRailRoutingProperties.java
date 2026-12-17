package pl.travelapi.routing.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * OpenRailRouting settings ({@code app.routing.rail.*}).
 *
 * @param profile routing profile of the server
 * @param connectTimeout kept short: the server is often not running, and saving a trip must not wait for it
 * @param readTimeout how long to wait for the route
 */
@ConfigurationProperties("app.routing.rail")
public record OpenRailRoutingProperties(
		String baseUrl,
		String userAgent,
		String profile,
		Duration connectTimeout,
		Duration readTimeout) {

	public OpenRailRoutingProperties {
		requireText(baseUrl, "base-url");
		requireText(userAgent, "user-agent");
		requireText(profile, "profile");
		requirePositive(connectTimeout, "connect-timeout");
		requirePositive(readTimeout, "read-timeout");
	}

	private static void requireText(String value, String name) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException("app.routing.rail." + name + " must be set.");
		}
	}

	private static void requirePositive(Duration value, String name) {
		if (value == null || !value.isPositive()) {
			throw new IllegalStateException("app.routing.rail." + name + " must be positive.");
		}
	}
}
