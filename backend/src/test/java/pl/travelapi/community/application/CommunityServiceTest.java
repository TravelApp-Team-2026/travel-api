package pl.travelapi.community.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pl.travelapi.community.application.CommunityService.PublicProfile;
import pl.travelapi.community.domain.TravelerSummary;
import pl.travelapi.community.infrastructure.TravelerRepository;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.statistics.application.StatisticsService;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.trip.domain.TransportMode;
import pl.travelapi.user.domain.User;

class CommunityServiceTest {

	private static final long USER_ID = 7L;

	private final TravelerRepository travelerRepository = mock(TravelerRepository.class);
	private final StatisticsService statisticsService = mock(StatisticsService.class);
	private final CommunityService service = new CommunityService(travelerRepository, statisticsService);

	@Test
	void shouldListAllPublicTravelersWithoutFilter() {
		List<TravelerSummary> travelers = List.of(new TravelerSummary(1L, "Anna", 2));
		when(travelerRepository.findPublicTravelers()).thenReturn(travelers);

		assertThat(service.findPublicTravelers(null)).isEqualTo(travelers);
		verify(travelerRepository, never()).findPublicTravelersByName(anyString());
	}

	@Test
	void shouldTreatBlankFilterAsNoFilter() {
		service.findPublicTravelers("   ");

		verify(travelerRepository).findPublicTravelers();
		verify(travelerRepository, never()).findPublicTravelersByName(anyString());
	}

	@Test
	void shouldStripFilterBeforeSearching() {
		service.findPublicTravelers("  An  ");

		verify(travelerRepository).findPublicTravelersByName("An");
	}

	@Test
	void shouldReturnProfileWithWholeHistoryStatistics() {
		User user = User.create("anna@example.com", "hash", "Anna", Instant.parse("2026-01-01T10:00:00Z"));
		user.updateProfile("Anna", "Podróżuję pociągiem.", true);
		TravelStatistics statistics = new TravelStatistics(0, BigDecimal.ZERO,
				Map.of(TransportMode.CAR, BigDecimal.ZERO, TransportMode.PLANE, BigDecimal.ZERO,
						TransportMode.TRAIN, BigDecimal.ZERO, TransportMode.OTHER, BigDecimal.ZERO),
				List.of(), 0, List.of());
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.of(user));
		when(statisticsService.statisticsFor(USER_ID, null)).thenReturn(statistics);

		PublicProfile profile = service.publicProfile(USER_ID);

		assertThat(profile.displayName()).isEqualTo("Anna");
		assertThat(profile.bio()).isEqualTo("Podróżuję pociągiem.");
		assertThat(profile.statistics()).isSameAs(statistics);
	}

	@Test
	void shouldThrowNotFoundForPrivateOrMissingProfileWithoutLoadingStatistics() {
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.publicProfile(USER_ID))
			.isInstanceOf(ResourceNotFoundException.class)
			.hasMessage(CommunityService.USER_NOT_FOUND_MESSAGE);
		verifyNoInteractions(statisticsService);
	}
}
