package pl.travelapi.routing.infrastructure;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import pl.travelapi.routing.domain.CarRouteProvider;
import pl.travelapi.routing.domain.TrainRouteProvider;
import pl.travelapi.shared.http.RequestSpacer;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ OsrmProperties.class, OpenRailRoutingProperties.class })
class RoutingConfig {

	// The spacer is not a bean: each external service has its own limit, and geocoding already has one.
	@Bean
	CarRouteProvider carRouteProvider(RestClient.Builder builder, OsrmProperties properties) {
		RequestSpacer requestSpacer = new RequestSpacer(properties.minRequestInterval(), properties.maxQueueWait(),
				System::nanoTime, TimeUnit.NANOSECONDS::sleep);
		return new OsrmCarRouteProvider(builder, properties, requestSpacer);
	}

	// No request spacing: this is our own server without public limits.
	@Bean
	TrainRouteProvider trainRouteProvider(RestClient.Builder builder, OpenRailRoutingProperties properties) {
		return new OpenRailRoutingTrainRouteProvider(builder.requestFactory(requestFactory(properties)), properties);
	}

	/** Replaces the common {@code spring.http.clients.*} timeouts for this client only. */
	static ClientHttpRequestFactory requestFactory(OpenRailRoutingProperties properties) {
		HttpClientSettings settings = HttpClientSettings.defaults()
			.withTimeouts(properties.connectTimeout(), properties.readTimeout());
		return ClientHttpRequestFactoryBuilder.detect().build(settings);
	}
}
