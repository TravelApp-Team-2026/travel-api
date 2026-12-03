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
import java.time.LocalDate;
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
import pl.travelapi.trip.api.TripResponse;
import pl.travelapi.trip.api.TripSummaryResponse;
import pl.travelapi.trip.application.TripService;
import pl.travelapi.trip.domain.TransportMode;
import pl.travelapi.trip.domain.TripNotFoundException;
import pl.travelapi.user.domain.User;

class CommunityServiceTest {

	private static final long USER_ID = 7L;

	private final TravelerRepository travelerRepository = mock(TravelerRepository.class);
	private static final long TRIP_ID = 12L;

	private final StatisticsService statisticsService = mock(StatisticsService.class);
	private final TripService tripService = mock(TripService.class);
	private final CommunityService service = new CommunityService(travelerRepository, statisticsService,
			tripService);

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

	@Test
	void shouldReturnTripsOfPublicTraveler() {
		List<TripSummaryResponse> trips = List.of(new TripSummaryResponse(TRIP_ID, "Majówka",
				LocalDate.parse("2026-05-01"), null, 2, new BigDecimal("530.41")));
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.of(publicUser()));
		when(tripService.list(USER_ID)).thenReturn(trips);

		assertThat(service.publicTrips(USER_ID)).isSameAs(trips);
	}

	@Test
	void shouldReturnTripOfPublicTraveler() {
		TripResponse trip = new TripResponse(TRIP_ID, "Majówka", null, LocalDate.parse("2026-05-01"), null,
				new BigDecimal("530.41"), List.of(), List.of());
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.of(publicUser()));
		when(tripService.get(USER_ID, TRIP_ID)).thenReturn(trip);

		assertThat(service.publicTrip(USER_ID, TRIP_ID)).isSameAs(trip);
	}

	@Test
	void shouldThrowNotFoundForTripsOfPrivateOrMissingProfileWithoutLoadingTrips() {
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.publicTrips(USER_ID))
			.isInstanceOf(ResourceNotFoundException.class)
			.hasMessage(CommunityService.USER_NOT_FOUND_MESSAGE);
		assertThatThrownBy(() -> service.publicTrip(USER_ID, TRIP_ID))
			.isInstanceOf(ResourceNotFoundException.class)
			.isNotInstanceOf(TripNotFoundException.class)
			.hasMessage(CommunityService.USER_NOT_FOUND_MESSAGE);
		verifyNoInteractions(tripService);
	}

	@Test
	void shouldPassOnNotFoundForTripOfAnotherUser() {
		when(travelerRepository.findPublicById(USER_ID)).thenReturn(Optional.of(publicUser()));
		when(tripService.get(USER_ID, TRIP_ID)).thenThrow(new TripNotFoundException());

		assertThatThrownBy(() -> service.publicTrip(USER_ID, TRIP_ID))
			.isInstanceOf(TripNotFoundException.class)
			.hasMessage("Nie znaleziono podróży.");
	}

	private static User publicUser() {
		User user = User.create("anna@example.com", "hash", "Anna", Instant.parse("2026-01-01T10:00:00Z"));
		user.updateProfile("Anna", null, true);
		return user;
	}
}
