package pl.travelapi.routing.infrastructure;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.Route;

/**
 * The part of the OpenRailRouting route response that the application uses. Distances are in metres and
 * GeoJSON coordinates are {@code [longitude, latitude]}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record OpenRailRoutingResponse(List<Path> paths) {

	private static final double METERS_PER_KM = 1000;

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Path(Double distance, LineString points) {

		private boolean isComplete() {
			return distance != null && distance >= 0 && points != null && points.isLine();
		}

		private Route toRoute() {
			List<GeoPoint> geometry = points.coordinates().stream()
				.map(position -> new GeoPoint(position.get(1), position.get(0)))
				.toList();
			return Route.of(geometry, distance / METERS_PER_KM);
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record LineString(List<List<Double>> coordinates) {

		private boolean isLine() {
			return coordinates != null && coordinates.size() >= 2
					&& coordinates.stream().allMatch(LineString::isPosition);
		}

		private static boolean isPosition(List<Double> position) {
			return position != null && position.size() >= 2 && position.stream().allMatch(Objects::nonNull);
		}
	}

	/** The first path, or empty when the response has no complete one. */
	Optional<Route> route() {
		if (paths == null || paths.isEmpty() || paths.getFirst() == null || !paths.getFirst().isComplete()) {
			return Optional.empty();
		}
		return Optional.of(paths.getFirst().toRoute());
	}
}
