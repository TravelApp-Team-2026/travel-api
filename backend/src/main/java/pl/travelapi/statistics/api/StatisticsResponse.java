package pl.travelapi.statistics.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import pl.travelapi.country.api.VisitedCountryResponse;
import pl.travelapi.statistics.domain.TravelStatistics;

public record StatisticsResponse(
		@Schema(description = "Liczba podróży", example = "5")
		long totalTrips,

		@Schema(description = "Łączny dystans podróży w km (suma `totalDistanceKm` podróży)", example = "11628.00")
		BigDecimal totalDistanceKm,

		DistanceByTransportModeResponse distanceByTransportMode,

		@Schema(description = "Liczba odwiedzonych krajów (długość `visitedCountries`)", example = "3")
		int visitedCountriesCount,

		@ArraySchema(arraySchema = @Schema(description = "Odwiedzone kraje, w tej samej kolejności co w "
				+ "`GET /api/v1/countries/visited`"))
		List<VisitedCountryResponse> visitedCountries,

		@Schema(description = "Liczba odwiedzonych miejsc: różnych par (nazwa miejsca, kraj); wielkość liter i spacje "
				+ "na początku i końcu nazwy nie mają znaczenia", example = "12")
		long visitedPlacesCount,

		@ArraySchema(arraySchema = @Schema(description = "Lata, w których zaczynają się podróże użytkownika, od "
				+ "najnowszego; zawsze z całej historii, niezależnie od parametru `year` (do filtra roku)"),
				schema = @Schema(example = "2026"))
		List<Integer> availableYears) {

	public static StatisticsResponse from(TravelStatistics statistics) {
		return new StatisticsResponse(statistics.totalTrips(), statistics.totalDistanceKm(),
				DistanceByTransportModeResponse.from(statistics.distanceByTransportMode()),
				statistics.visitedCountriesCount(),
				statistics.visitedCountries().stream().map(VisitedCountryResponse::from).toList(),
				statistics.visitedPlacesCount(), statistics.availableYears());
	}
}
