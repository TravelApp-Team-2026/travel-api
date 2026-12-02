package pl.travelapi.trip.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import pl.travelapi.trip.domain.Trip;

public record TripMapResponse(
		Long id,
		String title,
		LocalDate startDate,
		@Schema(nullable = true) LocalDate endDate,
		List<WaypointResponse> waypoints,
		List<SegmentResponse> segments) {

	/** Reads the stops and legs, so it has to be called inside the transaction that loaded the trip. */
	public static TripMapResponse from(Trip trip) {
		return new TripMapResponse(trip.getId(), trip.getTitle(), trip.getStartDate(), trip.getEndDate(),
				trip.getWaypoints().stream().map(WaypointResponse::from).toList(),
				trip.getSegments().stream().map(SegmentResponse::from).toList());
	}
}
