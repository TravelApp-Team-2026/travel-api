package pl.travelapi.statistics.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Distances with 2 decimal places, like {@code distance_km} in the database, also for zero. */
final class Kilometres {

	static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private Kilometres() {
	}

	static BigDecimal of(BigDecimal value) {
		return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
	}
}
