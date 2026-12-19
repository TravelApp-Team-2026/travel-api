package pl.travelapi.routing.infrastructure;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.GreatCircle;
import pl.travelapi.routing.domain.Route;

/**
 * The part of the Transitous (MOTIS) {@code /api/v6/plan} response that the application uses. A connection
 * (itinerary) is a list of legs: walking to the station, trains, transfers and walking to the destination.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record TransitousPlanResponse(List<Itinerary> itineraries) {

	/**
	 * Modes kept in the drawn line. {@code RAIL} in the request also returns {@code SUBWAY}; leaving it
	 * out would cut the line wherever a connection uses the metro.
	 */
	private static final Set<String> RAIL_MODES = Set.of("RAIL", "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL",
			"REGIONAL_FAST_RAIL", "REGIONAL_RAIL", "SUBURBAN", "SUBWAY");

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Itinerary(Integer transfers, List<Leg> legs) {

		private int transferCount() {
			return transfers == null ? Integer.MAX_VALUE : transfers;
		}

		private List<GeoPoint> railShape() {
			try {
				List<GeoPoint> shape = new ArrayList<>();
				for (Leg leg : legs == null ? List.<Leg>of() : legs) {
					if (leg != null && leg.isRail()) {
						for (GeoPoint point : leg.points()) {
							if (shape.isEmpty() || !shape.getLast().equals(point)) {
								shape.add(point);
							}
						}
					}
				}
				return shape;
			}
			catch (RuntimeException e) {
				return List.of();
			}
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Leg(String mode, Geometry legGeometry) {

		private boolean isRail() {
			return RAIL_MODES.contains(mode) && legGeometry != null && legGeometry.points() != null
					&& legGeometry.precision() != null;
		}

		private List<GeoPoint> points() {
			return EncodedPolyline.decode(legGeometry.points(), legGeometry.precision());
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record Geometry(String points, Integer precision) {
	}

	boolean hasConnection() {
		return itineraries != null && itineraries.stream().anyMatch(Objects::nonNull);
	}

	/**
	 * The route along the trains of the usable connection with the fewest transfers (the first of them,
	 * the earliest one, when several have the same number). A connection without a train shape is left
	 * out, so another connection from the same answer can still be used. Empty when none has a usable
	 * train shape. The length is measured along the shape.
	 */
	Optional<Route> route() {
		if (!hasConnection()) {
			return Optional.empty();
		}
		List<GeoPoint> shape = itineraries.stream()
			.filter(Objects::nonNull)
			.map(itinerary -> new Candidate(itinerary.transferCount(), itinerary.railShape()))
			.filter(candidate -> candidate.shape().size() >= 2)
			.min(Comparator.comparingInt(Candidate::transfers))
			.map(Candidate::shape)
			.orElse(List.of());
		if (shape.size() < 2) {
			return Optional.empty();
		}
		double distanceKm = 0;
		for (int i = 1; i < shape.size(); i++) {
			distanceKm += GreatCircle.distanceKm(shape.get(i - 1), shape.get(i));
		}
		return Optional.of(Route.of(shape, distanceKm));
	}

	private record Candidate(int transfers, List<GeoPoint> shape) {
	}
}
