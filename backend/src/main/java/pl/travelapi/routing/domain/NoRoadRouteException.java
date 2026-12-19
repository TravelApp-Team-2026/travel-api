package pl.travelapi.routing.domain;

/**
 * There is no road route between the two stops: OSRM found no way, or a stop is farther from any road
 * than the allowed snap distance. A car leg is then not saved at all, never as a straight line.
 */
public class NoRoadRouteException extends RuntimeException {

	public NoRoadRouteException() {
		super("No road route between the stops");
	}
}
