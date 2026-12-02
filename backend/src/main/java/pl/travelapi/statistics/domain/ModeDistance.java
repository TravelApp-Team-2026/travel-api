package pl.travelapi.statistics.domain;

import java.math.BigDecimal;
import pl.travelapi.trip.domain.TransportMode;

/** Sum of the distances of all legs travelled with one transport mode; filled directly by a query. */
public record ModeDistance(TransportMode transportMode, BigDecimal distanceKm) {

	public ModeDistance {
		distanceKm = Kilometres.of(distanceKm);
	}
}
