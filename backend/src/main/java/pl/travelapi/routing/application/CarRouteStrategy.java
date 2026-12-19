package pl.travelapi.routing.application;

import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import pl.travelapi.routing.domain.CarRouteProvider;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.routing.domain.RouteStrategy;
import pl.travelapi.trip.domain.TransportMode;

/**
 * Car legs: the road route and driving distance. When OSRM answers that there is no road route,
 * {@link pl.travelapi.routing.domain.NoRoadRouteException} is thrown. When the routing service cannot
 * answer at all, the leg becomes a straight line with the great-circle distance.
 */
@Component
public class CarRouteStrategy implements RouteStrategy {

	private final CarRouteProvider carRouteProvider;

	public CarRouteStrategy(CarRouteProvider carRouteProvider) {
		this.carRouteProvider = carRouteProvider;
	}

	@Override
	public Set<TransportMode> supportedModes() {
		return EnumSet.of(TransportMode.CAR);
	}

	@Override
	public Route calculate(GeoPoint from, GeoPoint to) {
		return carRouteProvider.findRoute(from, to).orElseGet(() -> Route.straightLine(from, to));
	}
}
