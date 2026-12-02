package pl.travelapi.support;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import pl.travelapi.routing.domain.CarRouteProvider;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;

/**
 * Road routes for integration tests, in place of OSRM. A leg without a prepared route has no road route,
 * so the car leg falls back to a straight line, as when OSRM is unavailable.
 * <p>
 * All integration tests share this bean, so a test class that prepares routes calls {@link #reset()} in
 * {@code @AfterEach}.
 */
public class StubCarRouteProvider implements CarRouteProvider {

	private final Map<Leg, Route> routes = new ConcurrentHashMap<>();

	public void willReturn(GeoPoint from, GeoPoint to, Route route) {
		routes.put(new Leg(from, to), route);
	}

	public void reset() {
		routes.clear();
	}

	@Override
	public Optional<Route> findRoute(GeoPoint from, GeoPoint to) {
		return Optional.ofNullable(routes.get(new Leg(from, to)));
	}

	private record Leg(GeoPoint from, GeoPoint to) {
	}
}
