package pl.travelapi.community.api;

import io.swagger.v3.oas.annotations.media.Schema;
import pl.travelapi.community.domain.TravelerSummary;

public record TravelerListResponse(
		@Schema(example = "1") long id,
		@Schema(example = "Anna") String displayName,
		@Schema(description = "Liczba wszystkich podróży użytkownika", example = "5") long tripCount) {

	public static TravelerListResponse from(TravelerSummary traveler) {
		return new TravelerListResponse(traveler.id(), traveler.displayName(), traveler.tripCount());
	}
}
