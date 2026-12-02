package pl.travelapi.trip.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.travelapi.trip.api.TripMapResponse;
import pl.travelapi.trip.domain.Trip;
import pl.travelapi.trip.infrastructure.TripRepository;

/** Read model for the global map: all trips of a user with stops and legs. */
@Service
public class TripMapService {

	private final TripRepository tripRepository;

	public TripMapService(TripRepository tripRepository) {
		this.tripRepository = tripRepository;
	}

	/**
	 * All trips of the user, newest first. Always two queries, however many trips there are: stops are
	 * fetched first, then the legs of the same managed trips.
	 */
	@Transactional(readOnly = true)
	public List<TripMapResponse> findAll(long userId) {
		List<Trip> trips = tripRepository.findWithWaypointsByUserId(userId);
		if (trips.isEmpty()) {
			return List.of();
		}
		tripRepository.findWithSegmentsByUserId(userId);
		return trips.stream().map(TripMapResponse::from).toList();
	}
}
