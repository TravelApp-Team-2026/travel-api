package pl.travelapi.community.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.travelapi.community.domain.TravelerSummary;
import pl.travelapi.community.infrastructure.TravelerRepository;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.statistics.application.StatisticsService;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.trip.api.TripResponse;
import pl.travelapi.trip.api.TripSummaryResponse;
import pl.travelapi.trip.application.TripService;
import pl.travelapi.trip.domain.TripNotFoundException;
import pl.travelapi.user.domain.User;

@Service
public class CommunityService {

	static final String USER_NOT_FOUND_MESSAGE = "Nie znaleziono użytkownika.";

	private final TravelerRepository travelerRepository;
	private final StatisticsService statisticsService;
	private final TripService tripService;

	public CommunityService(TravelerRepository travelerRepository, StatisticsService statisticsService,
			TripService tripService) {
		this.travelerRepository = travelerRepository;
		this.statisticsService = statisticsService;
		this.tripService = tripService;
	}

	/** Public travelers by display name; a blank query means all of them. */
	@Transactional(readOnly = true)
	public List<TravelerSummary> findPublicTravelers(String query) {
		if (query == null || query.isBlank()) {
			return travelerRepository.findPublicTravelers();
		}
		return travelerRepository.findPublicTravelersByName(query.strip());
	}

	/**
	 * Not one transaction on purpose: the statistics run in their own repeatable-read transaction.
	 *
	 * @throws ResourceNotFoundException if the user does not exist or the profile is private (the same answer,
	 *         so nobody can tell which)
	 */
	public PublicProfile publicProfile(long userId) {
		User user = findPublicUser(userId);
		return new PublicProfile(user.getDisplayName(), user.getBio(), statisticsService.statisticsFor(userId, null));
	}

	/**
	 * Trips of a public traveler, in the same form as the owner's own list. The profile is checked on every
	 * call, so switching it to private hides the trips at once.
	 *
	 * @throws ResourceNotFoundException if the user does not exist or the profile is private
	 */
	@Transactional(readOnly = true)
	public List<TripSummaryResponse> publicTrips(long userId) {
		findPublicUser(userId);
		return tripService.list(userId);
	}

	/**
	 * One trip of a public traveler with its stops and legs, in the same form as the owner's own trip.
	 *
	 * @throws ResourceNotFoundException if the user does not exist or the profile is private
	 * @throws TripNotFoundException if the trip does not exist or belongs to another user
	 */
	@Transactional(readOnly = true)
	public TripResponse publicTrip(long userId, long tripId) {
		findPublicUser(userId);
		return tripService.get(userId, tripId);
	}

	private User findPublicUser(long userId) {
		return travelerRepository.findPublicById(userId)
			.orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE));
	}

	public record PublicProfile(String displayName, String bio, TravelStatistics statistics) {
	}
}
