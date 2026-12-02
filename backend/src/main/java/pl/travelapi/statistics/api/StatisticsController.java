package pl.travelapi.statistics.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.travelapi.shared.config.OpenApiConfig;
import pl.travelapi.shared.security.JwtTokenService;
import pl.travelapi.shared.validation.YearParameter;
import pl.travelapi.statistics.application.StatisticsService;

@Tag(name = "Statystyki", description = "Statystyki podróży zalogowanego użytkownika")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(
		responseCode = "401",
		description = "Brak tokena, token nieprawidłowy lub wygasł",
		content = @Content(mediaType = "application/problem+json",
				schema = @Schema(implementation = ProblemDetail.class)))
@RestController
@RequestMapping("/api/v1/statistics")
public class StatisticsController {

	private final StatisticsService statisticsService;

	public StatisticsController(StatisticsService statisticsService) {
		this.statisticsService = statisticsService;
	}

	@Operation(
			summary = "Statystyki podróży",
			description = "Statystyki z całej historii albo z jednego roku. Z parametrem `year` liczą się tylko "
					+ "podróże rozpoczęte w tym roku (według daty rozpoczęcia, cała podróż należy do tego roku). "
					+ "Odwiedzone miejsce to unikalny przystanek: ta sama nazwa miejsca i ten sam kraj; wielkość "
					+ "liter i spacje na początku i końcu nazwy nie mają znaczenia (\"Kraków\" i \"kraków\" w Polsce "
					+ "to jedno miejsce), a to samo miejsce w kilku podróżach liczy się raz. Kraje liczą się jak w "
					+ "`GET /api/v1/countries/visited`. `distanceByTransportMode` zawsze ma klucze CAR, PLANE, TRAIN "
					+ "i OTHER, a ich suma równa się `totalDistanceKm`. `availableYears` zawsze obejmuje całą "
					+ "historię. Bez podróży wszystkie liczby to 0, a listy są puste.")
	@ApiResponse(responseCode = "200", description = "Statystyki (zera i puste listy, gdy brak podróży)")
	@ApiResponse(
			responseCode = "400",
			description = "Nieprawidłowy rok; komunikat w `fieldErrors.year`",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@GetMapping
	public StatisticsResponse statistics(@AuthenticationPrincipal Jwt jwt,
			@Parameter(description = "Rok rozpoczęcia podróży (" + YearParameter.MIN + "-" + YearParameter.MAX
					+ "); bez parametru cała historia",
					schema = @Schema(type = "integer", minimum = "1900", maximum = "2100"), example = "2026")
			@RequestParam(name = YearParameter.NAME, required = false) String year) {
		return StatisticsResponse.from(
				statisticsService.statisticsFor(JwtTokenService.userId(jwt), YearParameter.parse(year)));
	}
}
