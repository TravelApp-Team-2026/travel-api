package pl.travelapi.statistics.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import pl.travelapi.country.application.VisitedCountryService;
import pl.travelapi.country.domain.VisitedCountry;
import pl.travelapi.statistics.domain.ModeDistance;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.statistics.domain.TripTotals;
import pl.travelapi.statistics.infrastructure.StatisticsRepository;
import pl.travelapi.trip.domain.TransportMode;

@Service
public class StatisticsService {

	private final StatisticsRepository statisticsRepository;
	private final VisitedCountryService visitedCountryService;

	public StatisticsService(StatisticsRepository statisticsRepository, VisitedCountryService visitedCountryService) {
		this.statisticsRepository = statisticsRepository;
		this.visitedCountryService = visitedCountryService;
	}

	/**
	 * Statistics of any user's trips (the caller checks who may see them).
	 * <p>
	 * The queries run in one repeatable-read transaction, so they all see the same data: a trip saved in
	 * the meantime cannot make the distances by transport mode differ from the total.
	 *
	 * @param year only trips starting in this year; {@code null} means the whole history.
	 *        {@code availableYears} always covers the whole history.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public TravelStatistics statisticsFor(long userId, Year year) {
		TripTotals totals;
		List<ModeDistance> modeDistances;
		long visitedPlaces;
		if (year == null) {
			totals = statisticsRepository.totals(userId);
			modeDistances = statisticsRepository.distanceByMode(userId);
			visitedPlaces = statisticsRepository.visitedPlacesCount(userId);
		}
		else {
			LocalDate from = year.atDay(1);
			LocalDate to = year.plusYears(1).atDay(1);
			totals = statisticsRepository.totalsBetween(userId, from, to);
			modeDistances = statisticsRepository.distanceByModeBetween(userId, from, to);
			visitedPlaces = statisticsRepository.visitedPlacesCountBetween(userId, from, to);
		}
		List<VisitedCountry> countries = visitedCountryService.findVisited(userId, year);
		List<Integer> years = statisticsRepository.tripYears(userId);

		return new TravelStatistics(totals.tripCount(), totals.totalDistanceKm(), byMode(modeDistances), countries,
				visitedPlaces, years);
	}

	private static Map<TransportMode, BigDecimal> byMode(List<ModeDistance> modeDistances) {
		Map<TransportMode, BigDecimal> distances = new EnumMap<>(TransportMode.class);
		modeDistances.forEach(distance -> distances.put(distance.transportMode(), distance.distanceKm()));
		return distances;
	}
}
