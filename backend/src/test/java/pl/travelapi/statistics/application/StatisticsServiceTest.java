package pl.travelapi.statistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pl.travelapi.country.application.VisitedCountryService;
import pl.travelapi.country.domain.VisitedCountry;
import pl.travelapi.statistics.domain.ModeDistance;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.statistics.domain.TripTotals;
import pl.travelapi.statistics.infrastructure.StatisticsRepository;
import pl.travelapi.trip.domain.TransportMode;

class StatisticsServiceTest {

	private static final long USER_ID = 7L;
	private static final LocalDate FROM_2026 = LocalDate.of(2026, 1, 1);
	private static final LocalDate TO_2026 = LocalDate.of(2027, 1, 1);

	private final StatisticsRepository repository = mock(StatisticsRepository.class);
	private final VisitedCountryService visitedCountryService = mock(VisitedCountryService.class);
	private final StatisticsService service = new StatisticsService(repository, visitedCountryService);

	@Test
	void shouldCombineWholeHistoryWithoutYear() {
		List<VisitedCountry> countries = List.of(new VisitedCountry("PL", "Polska", 2),
				new VisitedCountry("CZ", "Czechy", 1));
		when(repository.totals(USER_ID)).thenReturn(new TripTotals(3, new BigDecimal("1234.50")));
		when(repository.distanceByMode(USER_ID)).thenReturn(List.of(
				new ModeDistance(TransportMode.PLANE, new BigDecimal("1000.00")),
				new ModeDistance(TransportMode.CAR, new BigDecimal("234.50"))));
		when(repository.visitedPlacesCount(USER_ID)).thenReturn(5L);
		when(repository.tripYears(USER_ID)).thenReturn(List.of(2026, 2025));
		when(visitedCountryService.findVisited(USER_ID, null)).thenReturn(countries);

		TravelStatistics statistics = service.statisticsFor(USER_ID, null);

		assertThat(statistics.totalTrips()).isEqualTo(3);
		assertThat(statistics.totalDistanceKm()).isEqualTo(new BigDecimal("1234.50"));
		assertThat(statistics.visitedPlacesCount()).isEqualTo(5);
		assertThat(statistics.visitedCountries()).isEqualTo(countries);
		assertThat(statistics.visitedCountriesCount()).isEqualTo(2);
		assertThat(statistics.availableYears()).containsExactly(2026, 2025);
	}

	@Test
	void shouldReturnEveryTransportModeWithZeroForUnusedOnes() {
		when(repository.totals(USER_ID)).thenReturn(new TripTotals(1, new BigDecimal("300.00")));
		when(repository.distanceByMode(USER_ID))
			.thenReturn(List.of(new ModeDistance(TransportMode.TRAIN, new BigDecimal("300.00"))));
		when(repository.tripYears(USER_ID)).thenReturn(List.of(2026));

		TravelStatistics statistics = service.statisticsFor(USER_ID, null);

		assertThat(statistics.distanceByTransportMode()).containsExactly(
				entry(TransportMode.CAR, "0.00"),
				entry(TransportMode.PLANE, "0.00"),
				entry(TransportMode.TRAIN, "300.00"),
				entry(TransportMode.OTHER, "0.00"));
	}

	@Test
	void shouldUseStartDatesOfGivenYearButAllYearsForTheYearFilter() {
		when(repository.totalsBetween(USER_ID, FROM_2026, TO_2026)).thenReturn(new TripTotals(1, new BigDecimal("10")));
		when(repository.distanceByModeBetween(USER_ID, FROM_2026, TO_2026))
			.thenReturn(List.of(new ModeDistance(TransportMode.OTHER, new BigDecimal("10"))));
		when(repository.visitedPlacesCountBetween(USER_ID, FROM_2026, TO_2026)).thenReturn(2L);
		when(repository.tripYears(USER_ID)).thenReturn(List.of(2026, 2024));
		when(visitedCountryService.findVisited(USER_ID, Year.of(2026)))
			.thenReturn(List.of(new VisitedCountry("AT", "Austria", 1)));

		TravelStatistics statistics = service.statisticsFor(USER_ID, Year.of(2026));

		assertThat(statistics.totalTrips()).isEqualTo(1);
		assertThat(statistics.totalDistanceKm()).isEqualTo(new BigDecimal("10.00"));
		assertThat(statistics.distanceByTransportMode().get(TransportMode.OTHER)).isEqualTo(new BigDecimal("10.00"));
		assertThat(statistics.visitedPlacesCount()).isEqualTo(2);
		assertThat(statistics.visitedCountries()).extracting(VisitedCountry::code).containsExactly("AT");
		assertThat(statistics.availableYears()).containsExactly(2026, 2024);
		verify(visitedCountryService).findVisited(USER_ID, Year.of(2026));
	}

	@Test
	void shouldReturnZerosAndEmptyListsWithoutTrips() {
		// count() and sum() over no rows: 0 and null
		when(repository.totals(USER_ID)).thenReturn(new TripTotals(0, null));
		when(repository.distanceByMode(USER_ID)).thenReturn(List.of());
		when(repository.tripYears(USER_ID)).thenReturn(List.of());
		when(visitedCountryService.findVisited(USER_ID, null)).thenReturn(List.of());

		TravelStatistics statistics = service.statisticsFor(USER_ID, null);

		assertThat(statistics.totalTrips()).isZero();
		assertThat(statistics.totalDistanceKm()).isEqualTo(new BigDecimal("0.00"));
		assertThat(statistics.distanceByTransportMode()).hasSize(4)
			.allSatisfy((mode, distance) -> assertThat(distance).isEqualTo(new BigDecimal("0.00")));
		assertThat(statistics.visitedPlacesCount()).isZero();
		assertThat(statistics.visitedCountries()).isEmpty();
		assertThat(statistics.visitedCountriesCount()).isZero();
		assertThat(statistics.availableYears()).isEmpty();
	}

	private static Map.Entry<TransportMode, BigDecimal> entry(TransportMode mode, String distance) {
		return Map.entry(mode, new BigDecimal(distance));
	}
}
