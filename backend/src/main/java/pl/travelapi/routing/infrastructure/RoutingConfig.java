package pl.travelapi.routing.infrastructure;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
@EnableConfigurationProperties({ OsrmProperties.class, OpenRailRoutingProperties.class, TransitousProperties.class })
class RoutingConfig {

	// The spacer is not a bean: each external service has its own limit, and geocoding already has one.
	@Bean
	CarRouteProvider carRouteProvider(RestClient.Builder builder, OsrmProperties properties) {
		RequestSpacer requestSpacer = new RequestSpacer(properties.minRequestInterval(), properties.maxQueueWait(),
				System::nanoTime, TimeUnit.NANOSECONDS::sleep);
		return new OsrmCarRouteProvider(builder, properties, requestSpacer);
	}

	/** Train routes from Transitous, the default ({@code app.routing.train-provider: transitous}). */
	@Bean
	@ConditionalOnProperty(name = "app.routing.train-provider", havingValue = "transitous", matchIfMissing = true)
	TrainRouteProvider transitousTrainRouteProvider(RestClient.Builder builder, TransitousProperties properties,
			Clock clock) {
		RequestSpacer requestSpacer = new RequestSpacer(properties.minRequestInterval(), properties.maxQueueWait(),
				System::nanoTime, TimeUnit.NANOSECONDS::sleep);
		return new TransitousTrainRouteProvider(
				builder.requestFactory(requestFactory(properties.connectTimeout(), properties.readTimeout())),
				properties, requestSpacer, clock);
	}

	/**
	 * Train routes from an own OpenRailRouting server ({@code app.routing.train-provider: openrailrouting}).
	 * No request spacing: this is our own server without public limits.
	 */
	@Bean
	@ConditionalOnProperty(name = "app.routing.train-provider", havingValue = "openrailrouting")
	TrainRouteProvider openRailRoutingTrainRouteProvider(RestClient.Builder builder,
			OpenRailRoutingProperties properties) {
		return new OpenRailRoutingTrainRouteProvider(builder.requestFactory(requestFactory(properties)), properties);
	}

	/** Replaces the common {@code spring.http.clients.*} timeouts for this client only. */
	static ClientHttpRequestFactory requestFactory(OpenRailRoutingProperties properties) {
		return requestFactory(properties.connectTimeout(), properties.readTimeout());
	}

	static ClientHttpRequestFactory requestFactory(Duration connectTimeout, Duration readTimeout) {
		HttpClientSettings settings = HttpClientSettings.defaults().withTimeouts(connectTimeout, readTimeout);
		return ClientHttpRequestFactoryBuilder.detect().build(settings);
	}
}
