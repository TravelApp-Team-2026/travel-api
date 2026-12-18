package pl.travelapi.routing.application;

import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.routing.domain.RouteStrategy;
import pl.travelapi.routing.domain.TrainRouteProvider;
import pl.travelapi.trip.domain.TransportMode;

/**
 * Train legs: the route along railway tracks. When the tracks do not connect the stops, the provider throws
 * {@link pl.travelapi.routing.domain.NoRailRouteException}. When the routing service cannot answer at all, the
 * leg becomes a straight line with the great-circle distance.
 */
@Component
public class TrainRouteStrategy implements RouteStrategy {

	private final TrainRouteProvider trainRouteProvider;

	public TrainRouteStrategy(TrainRouteProvider trainRouteProvider) {
		this.trainRouteProvider = trainRouteProvider;
	}

	@Override
	public Set<TransportMode> supportedModes() {
		return EnumSet.of(TransportMode.TRAIN);
	}

	@Override
	public Route calculate(GeoPoint from, GeoPoint to) {
		return trainRouteProvider.findRoute(from, to).orElseGet(() -> Route.straightLine(from, to));
	}
}
