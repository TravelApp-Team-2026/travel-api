package pl.travelapi.trip.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import pl.travelapi.routing.application.RouteCalculator;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.NoRailRouteException;
import pl.travelapi.routing.domain.NoRoadRouteException;
import pl.travelapi.shared.exception.InvalidRequestException;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.trip.api.SaveTripRequest;
import pl.travelapi.trip.api.WaypointRequest;
import pl.travelapi.trip.domain.GeometryJson;
import pl.travelapi.trip.domain.TransportMode;
import pl.travelapi.trip.domain.Trip;
import pl.travelapi.trip.domain.TripSegment;
import pl.travelapi.trip.domain.Waypoint;

/** Routes of the legs of a trip. */
@Service
public class TripRouteService {

	private final RouteCalculator routeCalculator;

	public TripRouteService(RouteCalculator routeCalculator) {
		this.routeCalculator = routeCalculator;
	}

	/**
	 * Routes already saved with the trip. Reads the stops and legs, so it has to be called inside the
	 * transaction that loaded the trip. Legs saved without geometry are left out.
	 */
	Map<TripLeg, Route> storedRoutes(Trip trip) {
		List<Waypoint> stops = trip.getWaypoints();
		Map<TripLeg, Route> routes = new HashMap<>();
		for (TripSegment segment : trip.getSegments()) {
			List<GeoPoint> geometry = GeometryJson.read(segment.getGeometryJson());
			if (geometry.isEmpty()) {
				continue;
			}
			int start = segment.getSegmentOrder();
			TripLeg leg = new TripLeg(segment.getTransportMode(), point(stops.get(start)), point(stops.get(start + 1)));
			routes.put(leg, new Route(geometry, segment.getDistanceKm()));
		}
		return routes;
	}

	/**
	 * One route per leg, in travel order. A leg found in {@code storedRoutes} keeps its route, unless a
	 * car or train leg was saved as a straight line: that line is calculated again, so a temporary failure
	 * of the routing service does not stay on the map. The others are calculated one by one. This may call
	 * an external service, so it must not run in a database transaction. Every car or train leg without a
	 * route is reported (HTTP 400 with {@code fieldErrors} {@code segments[0]}, {@code segments[1]}, …),
	 * so the form can mark each leg that failed.
	 */
	List<Route> routesFor(SaveTripRequest request, Map<TripLeg, Route> storedRoutes) {
		List<Route> routes = new ArrayList<>();
		Map<String, String> missing = new LinkedHashMap<>();
		for (int index = 0; index < request.segments().size(); index++) {
			try {
				routes.add(route(leg(request, index), storedRoutes));
			}
			catch (NoRailRouteException | NoRoadRouteException e) {
				missing.put("segments[" + index + "]",
						"Nie znaleziono trasy. Zmień punkty docelowe lub środek transportu na \"inny\".");
			}
		}
		if (!missing.isEmpty()) {
			throw new InvalidRequestException(missing);
		}
		return routes;
	}

	private Route route(TripLeg leg, Map<TripLeg, Route> storedRoutes) {
		Route stored = storedRoutes.get(leg);
		if (stored != null && !straightFallback(leg, stored)) {
			return stored;
		}
		return routeCalculator.calculate(leg.transportMode(), leg.from(), leg.to());
	}

	/** A car or train leg saved while the routing service could not answer is only the two stops. */
	private static boolean straightFallback(TripLeg leg, Route stored) {
		boolean routedMode = leg.transportMode() == TransportMode.CAR || leg.transportMode() == TransportMode.TRAIN;
		return routedMode && stored.geometry().equals(List.of(leg.from(), leg.to()));
	}

	private static TripLeg leg(SaveTripRequest request, int index) {
		return new TripLeg(request.segments().get(index).transportMode(),
				point(request.waypoints().get(index)), point(request.waypoints().get(index + 1)));
	}

	private static GeoPoint point(WaypointRequest waypoint) {
		return new GeoPoint(waypoint.latitude(), waypoint.longitude());
	}

	private static GeoPoint point(Waypoint waypoint) {
		return new GeoPoint(waypoint.getLatitude(), waypoint.getLongitude());
	}
}
