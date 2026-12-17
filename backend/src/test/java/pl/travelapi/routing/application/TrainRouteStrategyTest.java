package pl.travelapi.routing.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pl.travelapi.routing.domain.GeoPoint;
import pl.travelapi.routing.domain.GreatCircle;
import pl.travelapi.routing.domain.Route;
import pl.travelapi.trip.domain.TransportMode;

class TrainRouteStrategyTest {

	private static final GeoPoint WARSAW = new GeoPoint(52.2297, 21.0122);
	private static final GeoPoint KRAKOW = new GeoPoint(50.0647, 19.9450);

	@Test
	void shouldSupportOnlyTrain() {
		TrainRouteStrategy strategy = new TrainRouteStrategy((from, to) -> Optional.empty());

		assertThat(strategy.supportedModes()).containsExactly(TransportMode.TRAIN);
	}

	@Test
	void shouldReturnRailwayRouteFromProvider() {
		Route railway = Route.of(List.of(WARSAW, new GeoPoint(51.4, 20.6), KRAKOW), 300.77);
		TrainRouteStrategy strategy = new TrainRouteStrategy((from, to) -> Optional.of(railway));

		assertThat(strategy.calculate(WARSAW, KRAKOW)).isEqualTo(railway);
	}

	@Test
	void shouldFallBackToStraightLineWhenThereIsNoRailwayRoute() {
		TrainRouteStrategy strategy = new TrainRouteStrategy((from, to) -> Optional.empty());

		Route route = strategy.calculate(WARSAW, KRAKOW);

		assertThat(route).isEqualTo(Route.of(List.of(WARSAW, KRAKOW), GreatCircle.distanceKm(WARSAW, KRAKOW)));
	}
}
