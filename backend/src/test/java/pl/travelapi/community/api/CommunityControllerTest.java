package pl.travelapi.community.api;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.travelapi.community.application.CommunityService;
import pl.travelapi.community.application.CommunityService.PublicProfile;
import pl.travelapi.community.domain.TravelerSummary;
import pl.travelapi.country.domain.VisitedCountry;
import pl.travelapi.shared.config.SecurityConfig;
import pl.travelapi.shared.exception.GlobalExceptionHandler;
import pl.travelapi.shared.exception.ResourceNotFoundException;
import pl.travelapi.shared.security.RestSecurityExceptionHandler;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.support.NoRevokedTokensConfiguration;
import pl.travelapi.trip.api.GeometryPointResponse;
import pl.travelapi.trip.api.SegmentResponse;
import pl.travelapi.trip.api.TripResponse;
import pl.travelapi.trip.api.TripSummaryResponse;
import pl.travelapi.trip.api.WaypointResponse;
import pl.travelapi.trip.domain.TransportMode;
import pl.travelapi.trip.domain.TripNotFoundException;

@WebMvcTest(CommunityController.class)
@Import({ GlobalExceptionHandler.class, SecurityConfig.class, RestSecurityExceptionHandler.class,
		NoRevokedTokensConfiguration.class })
class CommunityControllerTest {

	private static final String TRAVELERS_URL = "/api/v1/community/travelers";
	private static final long USER_ID = 7L;
	private static final long TRIP_ID = 12L;
	private static final String USER_NOT_FOUND = "Nie znaleziono użytkownika.";

	private final MockMvc mockMvc;

	@MockitoBean
	private CommunityService communityService;

	@Autowired
	CommunityControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private static RequestPostProcessor loggedIn() {
		return jwt().jwt(token -> token.subject("1"));
	}

	@Test
	void shouldListPublicTravelers() throws Exception {
		when(communityService.findPublicTravelers("anna"))
			.thenReturn(List.of(new TravelerSummary(USER_ID, "Anna", 5)));

		mockMvc.perform(get(TRAVELERS_URL).param("q", "anna").with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(USER_ID))
			.andExpect(jsonPath("$[0].displayName").value("Anna"))
			.andExpect(jsonPath("$[0].tripCount").value(5))
			.andExpect(jsonPath("$[0].email").doesNotExist());
	}

	@Test
	void shouldListAllPublicTravelersWithoutQuery() throws Exception {
		when(communityService.findPublicTravelers(null)).thenReturn(List.of());

		mockMvc.perform(get(TRAVELERS_URL).with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void shouldReturnPublicProfile() throws Exception {
		TravelStatistics statistics = new TravelStatistics(1, new BigDecimal("530.41"),
				Map.of(TransportMode.TRAIN, new BigDecimal("530.41")),
				List.of(new VisitedCountry("PL", "Polska", 1)), 2, List.of(2026));
		when(communityService.publicProfile(USER_ID))
			.thenReturn(new PublicProfile("Anna", "Podróżuję pociągiem.", statistics));

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID).with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.displayName").value("Anna"))
			.andExpect(jsonPath("$.bio").value("Podróżuję pociągiem."))
			.andExpect(jsonPath("$.statistics.totalTrips").value(1))
			.andExpect(jsonPath("$.statistics.distanceByTransportMode.TRAIN").value(530.41))
			.andExpect(jsonPath("$.statistics.distanceByTransportMode.CAR").value(0))
			.andExpect(jsonPath("$.statistics.visitedCountries[0].code").value("PL"))
			.andExpect(jsonPath("$.statistics.availableYears[0]").value(2026))
			.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void shouldReturn404WithPolishMessageForPrivateOrMissingProfile() throws Exception {
		when(communityService.publicProfile(USER_ID)).thenThrow(new ResourceNotFoundException(USER_NOT_FOUND));

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID).with(loggedIn()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
	}

	@Test
	void shouldListTripsOfPublicTraveler() throws Exception {
		when(communityService.publicTrips(USER_ID)).thenReturn(List.of(new TripSummaryResponse(TRIP_ID, "Majówka",
				LocalDate.parse("2026-05-01"), LocalDate.parse("2026-05-03"), 2, new BigDecimal("530.41"))));

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips").with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(TRIP_ID))
			.andExpect(jsonPath("$[0].title").value("Majówka"))
			.andExpect(jsonPath("$[0].startDate").value("2026-05-01"))
			.andExpect(jsonPath("$[0].endDate").value("2026-05-03"))
			.andExpect(jsonPath("$[0].stopCount").value(2))
			.andExpect(jsonPath("$[0].totalDistanceKm").value(530.41));
	}

	@Test
	void shouldReturnTripOfPublicTravelerWithStopsAndGeometry() throws Exception {
		when(communityService.publicTrip(USER_ID, TRIP_ID)).thenReturn(new TripResponse(TRIP_ID, "Majówka",
				"Pociągiem do Berlina.", LocalDate.parse("2026-05-01"), null, new BigDecimal("530.41"),
				List.of(new WaypointResponse(0, "Kraków", 50.06, 19.94, "PL", "Polska"),
						new WaypointResponse(1, "Berlin", 52.52, 13.40, "DE", "Niemcy")),
				List.of(new SegmentResponse(0, TransportMode.TRAIN, new BigDecimal("530.41"),
						List.of(new GeometryPointResponse(50.06, 19.94), new GeometryPointResponse(52.52, 13.40))))));

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips/" + TRIP_ID).with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(TRIP_ID))
			.andExpect(jsonPath("$.description").value("Pociągiem do Berlina."))
			.andExpect(jsonPath("$.waypoints.length()").value(2))
			.andExpect(jsonPath("$.waypoints[1].placeName").value("Berlin"))
			.andExpect(jsonPath("$.waypoints[1].countryCode").value("DE"))
			.andExpect(jsonPath("$.segments[0].transportMode").value("TRAIN"))
			.andExpect(jsonPath("$.segments[0].distanceKm").value(530.41))
			.andExpect(jsonPath("$.segments[0].geometry.length()").value(2))
			.andExpect(jsonPath("$.segments[0].geometry[1].latitude").value(52.52))
			.andExpect(jsonPath("$.segments[0].geometry[1].longitude").value(13.40));
	}

	@Test
	void shouldReturn404WithPolishMessageForTripsOfPrivateOrMissingProfile() throws Exception {
		when(communityService.publicTrips(USER_ID)).thenThrow(new ResourceNotFoundException(USER_NOT_FOUND));
		when(communityService.publicTrip(USER_ID, TRIP_ID)).thenThrow(new ResourceNotFoundException(USER_NOT_FOUND));

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips").with(loggedIn()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips/" + TRIP_ID).with(loggedIn()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value(USER_NOT_FOUND));
	}

	@Test
	void shouldReturn404WithPolishMessageForTripOfAnotherUser() throws Exception {
		when(communityService.publicTrip(USER_ID, TRIP_ID)).thenThrow(new TripNotFoundException());

		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips/" + TRIP_ID).with(loggedIn()))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Nie znaleziono podróży."));
	}

	@Test
	void shouldRequireToken() throws Exception {
		mockMvc.perform(get(TRAVELERS_URL)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(TRAVELERS_URL + "/" + USER_ID + "/trips/" + TRIP_ID))
			.andExpect(status().isUnauthorized());
		verifyNoInteractions(communityService);
	}
}
