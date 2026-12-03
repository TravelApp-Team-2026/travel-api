package pl.travelapi.community.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.travelapi.community.application.CommunityService;
import pl.travelapi.shared.config.OpenApiConfig;
import pl.travelapi.trip.api.TripResponse;
import pl.travelapi.trip.api.TripSummaryResponse;

@Tag(name = "Społeczność", description = "Publiczne profile i podróże podróżników")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@ApiResponse(
		responseCode = "401",
		description = "Brak tokena, token nieprawidłowy lub wygasł",
		content = @Content(mediaType = "application/problem+json",
				schema = @Schema(implementation = ProblemDetail.class)))
@RestController
@RequestMapping("/api/v1/community/travelers")
public class CommunityController {

	private final CommunityService communityService;

	public CommunityController(CommunityService communityService) {
		this.communityService = communityService;
	}

	@Operation(
			summary = "Lista publicznych podróżników",
			description = "Tylko użytkownicy z publicznym profilem, alfabetycznie po nazwie. Każdy element ma nazwę "
					+ "wyświetlaną i liczbę podróży; nigdy e-mail.")
	@ApiResponse(responseCode = "200", description = "Lista podróżników (pusta, gdy brak dopasowań)")
	@GetMapping
	public List<TravelerListResponse> travelers(
			@Parameter(description = "Fragment nazwy wyświetlanej, bez rozróżniania wielkości liter; znaki `%` i `_` "
					+ "są zwykłym tekstem. Pusty lub pominięty: wszyscy publiczni podróżnicy.", example = "anna")
			@RequestParam(name = "q", required = false) String q) {
		return communityService.findPublicTravelers(q).stream().map(TravelerListResponse::from).toList();
	}

	@Operation(
			summary = "Publiczny profil podróżnika",
			description = "Nazwa, opis „O mnie” i statystyki z całej historii. Profil prywatny i nieistniejące konto "
					+ "dają ten sam błąd 404.")
	@ApiResponse(responseCode = "200", description = "Publiczny profil")
	@ApiResponse(
			responseCode = "404",
			description = "Profil prywatny albo konto nie istnieje",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@GetMapping("/{userId}")
	public PublicProfileResponse profile(@PathVariable long userId) {
		return PublicProfileResponse.from(communityService.publicProfile(userId));
	}

	@Operation(
			summary = "Podróże publicznego podróżnika",
			description = "Tylko do odczytu. Format i kolejność jak w `GET /api/v1/trips` (od najnowszej). Publiczność "
					+ "profilu jest sprawdzana przy każdym żądaniu, więc po przejściu profilu na prywatny podróże "
					+ "od razu przestają być widoczne. Profil prywatny i nieistniejące konto dają ten sam błąd 404.")
	@ApiResponse(responseCode = "200", description = "Lista podróży (pusta, gdy brak)")
	@ApiResponse(
			responseCode = "404",
			description = "„Nie znaleziono użytkownika.”: profil prywatny albo konto nie istnieje",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@GetMapping("/{userId}/trips")
	public List<TripSummaryResponse> trips(
			@Parameter(description = "ID podróżnika z listy podróżników", example = "1") @PathVariable long userId) {
		return communityService.publicTrips(userId);
	}

	@Operation(
			summary = "Szczegóły podróży publicznego podróżnika",
			description = "Tylko do odczytu. Format jak w `GET /api/v1/trips/{id}`: przystanki i odcinki w kolejności "
					+ "podróży, każdy odcinek z `distanceKm` i linią `geometry`. Publiczność profilu jest sprawdzana "
					+ "przy każdym żądaniu, więc po przejściu profilu na prywatny podróż od razu przestaje być "
					+ "widoczna.")
	@ApiResponse(responseCode = "200", description = "Podróż")
	@ApiResponse(
			responseCode = "404",
			description = "„Nie znaleziono użytkownika.”: profil prywatny albo konto nie istnieje. "
					+ "„Nie znaleziono podróży.”: podróż nie istnieje albo należy do innego użytkownika.",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@GetMapping("/{userId}/trips/{tripId}")
	public TripResponse trip(
			@Parameter(description = "ID podróżnika z listy podróżników", example = "1") @PathVariable long userId,
			@Parameter(description = "ID podróży z listy podróży tego podróżnika", example = "12")
			@PathVariable long tripId) {
		return communityService.publicTrip(userId, tripId);
	}
}
