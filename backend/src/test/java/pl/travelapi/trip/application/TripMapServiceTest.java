package pl.travelapi.trip.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.travelapi.trip.api.TripMapResponse;
import pl.travelapi.trip.domain.Trip;
import pl.travelapi.trip.infrastructure.TripRepository;
import pl.travelapi.user.domain.User;

@ExtendWith(MockitoExtension.class)
class TripMapServiceTest {

	private static final long USER_ID = 7L;

	@Mock
	private TripRepository tripRepository;

	@InjectMocks
	private TripMapService tripMapService;

	@Test
	void shouldReturnEmptyListAndSkipSegmentsQueryWhenUserHasNoTrips() {
		when(tripRepository.findWithWaypointsByUserId(USER_ID)).thenReturn(List.of());

		List<TripMapResponse> result = tripMapService.findAll(USER_ID);

		assertThat(result).isEmpty();
		verify(tripRepository, never()).findWithSegmentsByUserId(anyLong());
	}

	@Test
	void shouldLoadSegmentsAfterWaypointsAndKeepRepositoryOrder() {
		when(tripRepository.findWithWaypointsByUserId(USER_ID))
			.thenReturn(List.of(trip("Newer", LocalDate.of(2026, 6, 1)), trip("Older", LocalDate.of(2026, 1, 10))));

		List<TripMapResponse> result = tripMapService.findAll(USER_ID);

		assertThat(result).extracting(TripMapResponse::title).containsExactly("Newer", "Older");
		InOrder order = inOrder(tripRepository);
		order.verify(tripRepository).findWithWaypointsByUserId(USER_ID);
		order.verify(tripRepository).findWithSegmentsByUserId(USER_ID);
	}

	private static Trip trip(String title, LocalDate startDate) {
		User owner = User.create("anna@example.com", "hash", "Anna", Instant.parse("2026-01-01T10:00:00Z"));
		return Trip.create(owner, title, null, startDate, null);
	}
}
