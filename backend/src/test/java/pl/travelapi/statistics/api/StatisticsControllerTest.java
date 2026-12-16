package pl.travelapi.statistics.api;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pl.travelapi.country.domain.VisitedCountry;
import pl.travelapi.shared.config.SecurityConfig;
import pl.travelapi.shared.exception.GlobalExceptionHandler;
import pl.travelapi.shared.security.RestSecurityExceptionHandler;
import pl.travelapi.statistics.application.StatisticsService;
import pl.travelapi.statistics.domain.TravelStatistics;
import pl.travelapi.support.NoRevokedTokensConfiguration;
import pl.travelapi.trip.domain.TransportMode;

@WebMvcTest(StatisticsController.class)
@Import({ GlobalExceptionHandler.class, SecurityConfig.class, RestSecurityExceptionHandler.class,
		NoRevokedTokensConfiguration.class })
class StatisticsControllerTest {

	private static final String STATISTICS_URL = "/api/v1/statistics";

	private final MockMvc mockMvc;

	@MockitoBean
	private StatisticsService statisticsService;

	@Autowired
	StatisticsControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	private static RequestPostProcessor loggedIn() {
		return jwt().jwt(token -> token.subject("1"));
	}

	@Test
	void shouldReturnStatisticsOfLoggedInUser() throws Exception {
		when(statisticsService.statisticsFor(1L, null)).thenReturn(new TravelStatistics(5,
				new BigDecimal("11628.00"),
				Map.of(TransportMode.CAR, new BigDecimal("1030.00"), TransportMode.PLANE, new BigDecimal("9043.00"),
						TransportMode.TRAIN, new BigDecimal("1510.00"), TransportMode.OTHER, new BigDecimal("45.00")),
				List.of(new VisitedCountry("PL", "Polska", 3), new VisitedCountry("CZ", "Czechy", 2)), 12,
				List.of(2026, 2025, 2024)));

		mockMvc.perform(get(STATISTICS_URL).with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(5))
			.andExpect(jsonPath("$.totalDistanceKm").value(11628.00))
			.andExpect(jsonPath("$.distanceByTransportMode.CAR").value(1030.00))
			.andExpect(jsonPath("$.distanceByTransportMode.PLANE").value(9043.00))
			.andExpect(jsonPath("$.distanceByTransportMode.TRAIN").value(1510.00))
			.andExpect(jsonPath("$.distanceByTransportMode.OTHER").value(45.00))
			.andExpect(jsonPath("$.visitedCountriesCount").value(2))
			.andExpect(jsonPath("$.visitedCountries[0].code").value("PL"))
			.andExpect(jsonPath("$.visitedCountries[0].name").value("Polska"))
			.andExpect(jsonPath("$.visitedCountries[0].tripCount").value(3))
			.andExpect(jsonPath("$.visitedCountries[1].code").value("CZ"))
			.andExpect(jsonPath("$.visitedPlacesCount").value(12))
			.andExpect(jsonPath("$.availableYears").value(Matchers.contains(2026, 2025, 2024)));
	}

	@Test
	void shouldReturnAllTransportModesAndEmptyListsWithoutTrips() throws Exception {
		when(statisticsService.statisticsFor(1L, Year.of(2026)))
			.thenReturn(new TravelStatistics(0, null, Map.of(), List.of(), 0, List.of()));

		mockMvc.perform(get(STATISTICS_URL).param("year", "2026").with(loggedIn()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalTrips").value(0))
			.andExpect(jsonPath("$.totalDistanceKm").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.length()").value(4))
			.andExpect(jsonPath("$.distanceByTransportMode.CAR").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.PLANE").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.TRAIN").value(0))
			.andExpect(jsonPath("$.distanceByTransportMode.OTHER").value(0))
			.andExpect(jsonPath("$.visitedCountriesCount").value(0))
			.andExpect(jsonPath("$.visitedCountries.length()").value(0))
			.andExpect(jsonPath("$.visitedPlacesCount").value(0))
			.andExpect(jsonPath("$.availableYears.length()").value(0));
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc", "1800", "2101", "2026.5" })
	void shouldReturn400WithPolishMessageForInvalidYear(String year) throws Exception {
		mockMvc.perform(get(STATISTICS_URL).param("year", year).with(loggedIn()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.title").value("Nieprawidłowe żądanie"))
			.andExpect(jsonPath("$.fieldErrors.year").value("Rok musi być liczbą od 1900 do 2100."));

		verifyNoInteractions(statisticsService);
	}

	@Test
	void shouldReturn401WithoutToken() throws Exception {
		mockMvc.perform(get(STATISTICS_URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.title").value("Brak autoryzacji"));

		verifyNoInteractions(statisticsService);
	}
}
