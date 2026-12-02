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

@Tag(name = "Społeczność", description = "Publiczne profile podróżników")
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
}
