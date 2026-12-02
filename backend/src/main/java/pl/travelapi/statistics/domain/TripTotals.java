package pl.travelapi.statistics.domain;

import java.math.BigDecimal;

/**
 * Number of trips and the sum of their distances; filled directly by a query.
 *
 * @param totalDistanceKm the SQL sum, {@code null} when there are no trips (then 0.00)
 */
public record TripTotals(long tripCount, BigDecimal totalDistanceKm) {

	public TripTotals {
		totalDistanceKm = Kilometres.of(totalDistanceKm);
	}
}
