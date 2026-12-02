package pl.travelapi.community.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.travelapi.community.domain.TravelerSummary;
import pl.travelapi.community.infrastructure.TravelerRepository;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.statistics.application.StatisticsService;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.user.domain.User;

@Service
public class CommunityService {

	static final String USER_NOT_FOUND_MESSAGE = "Nie znaleziono użytkownika.";

	private final TravelerRepository travelerRepository;
	private final StatisticsService statisticsService;

	public CommunityService(TravelerRepository travelerRepository, StatisticsService statisticsService) {
		this.travelerRepository = travelerRepository;
		this.statisticsService = statisticsService;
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
		User user = travelerRepository.findPublicById(userId)
			.orElseThrow(() -> new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE));
		return new PublicProfile(user.getDisplayName(), user.getBio(), statisticsService.statisticsFor(userId, null));
	}

	public record PublicProfile(String displayName, String bio, TravelStatistics statistics) {
	}
}
