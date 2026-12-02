package pl.travelapi.statistics.domain;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import pl.travelapi.country.domain.VisitedCountry;
import pl.travelapi.trip.domain.TransportMode;

/**
 * Aggregated statistics of one user's trips.
 *
 * @param distanceByTransportMode a value for every transport mode, 0.00 when the mode was not used
 * @param visitedCountries in the order of {@code VisitedCountryService}
 * @param visitedPlacesCount different (place name, country) pairs; see {@code StatisticsRepository}
 * @param availableYears years in which the user's trips start, newest first, always from the whole history
 */
public record TravelStatistics(
		long totalTrips,
		BigDecimal totalDistanceKm,
		Map<TransportMode, BigDecimal> distanceByTransportMode,
		List<VisitedCountry> visitedCountries,
		long visitedPlacesCount,
		List<Integer> availableYears) {

	public TravelStatistics {
		totalDistanceKm = Kilometres.of(totalDistanceKm);
		EnumMap<TransportMode, BigDecimal> distances = new EnumMap<>(TransportMode.class);
		for (TransportMode mode : TransportMode.values()) {
			distances.put(mode, Kilometres.of(distanceByTransportMode.get(mode)));
		}
		distanceByTransportMode = Collections.unmodifiableMap(distances);
		visitedCountries = List.copyOf(visitedCountries);
		availableYears = List.copyOf(availableYears);
	}

	public int visitedCountriesCount() {
		return visitedCountries.size();
	}
}
