package pl.travelapi.routing.domain;

import java.util.Optional;

/** Source of road routes for car legs. */
public interface CarRouteProvider {

	/**
	 * Finds a driving route between two points.
	 *
	 * @return the road route, or empty when the routing service is unavailable
	 * @throws NoRoadRouteException when OSRM answers that there is no road route
	 */
	Optional<Route> findRoute(GeoPoint from, GeoPoint to);
}
