package pl.travelapi.community.api;

import io.swagger.v3.oas.annotations.media.Schema;
import pl.travelapi.community.application.CommunityService.PublicProfile;
import pl.travelapi.statistics.api.StatisticsResponse;

public record PublicProfileResponse(
		@Schema(example = "Anna") String displayName,
		@Schema(example = "Podróżuję głównie pociągiem.", nullable = true) String bio,
		@Schema(description = "Statystyki z całej historii, w tym samym kształcie co `GET /api/v1/statistics`")
		StatisticsResponse statistics) {

	public static PublicProfileResponse from(PublicProfile profile) {
		return new PublicProfileResponse(profile.displayName(), profile.bio(),
				StatisticsResponse.from(profile.statistics()));
	}
}
