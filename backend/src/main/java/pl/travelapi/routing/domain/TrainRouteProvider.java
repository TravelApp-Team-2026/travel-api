package pl.travelapi.routing.domain;

import java.util.Optional;

/** Source of railway routes for train legs. */
public interface TrainRouteProvider {

	/**
	 * Finds a route along railway tracks between two points.
	 *
	 * @return the railway route, or empty when there is no usable route or the routing service is
	 *         unavailable
	 */
	Optional<Route> findRoute(GeoPoint from, GeoPoint to);
}
