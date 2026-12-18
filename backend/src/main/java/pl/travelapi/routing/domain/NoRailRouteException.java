package pl.travelapi.routing.domain;

/**
 * There is no way along railway tracks between the two stops: a stop is far from any track, outside the
 * railway data, or the tracks are not connected. A train leg is then not saved at all, never as a straight
 * line, so a route cannot jump over a gap in the tracks.
 */
public class NoRailRouteException extends RuntimeException {

	public NoRailRouteException() {
		super("No railway route between the stops");
	}
}
