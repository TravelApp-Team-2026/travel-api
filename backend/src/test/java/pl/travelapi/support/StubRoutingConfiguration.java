package pl.travelapi.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces OSRM with {@link StubCarRouteProvider} and OpenRailRouting with {@link StubTrainRouteProvider}
 * in the shared integration test context, so no test calls a real routing server.
 */
@TestConfiguration(proxyBeanMethods = false)
public class StubRoutingConfiguration {

	@Bean
	@Primary
	StubCarRouteProvider stubCarRouteProvider() {
		return new StubCarRouteProvider();
	}

	@Bean
	@Primary
	StubTrainRouteProvider stubTrainRouteProvider() {
		return new StubTrainRouteProvider();
	}
}
