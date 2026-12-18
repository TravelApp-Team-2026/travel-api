package pl.travelapi.routing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import pl.travelapi.routing.domain.GeoPoint;

class EncodedPolylineTest {

	@Test
	void shouldDecodeTheExampleOfTheFormatDescription() {
		// The example from Google's description of the format, precision 5.
		assertThat(EncodedPolyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 5)).containsExactly(
				new GeoPoint(38.5, -120.2), new GeoPoint(40.7, -120.95), new GeoPoint(43.252, -126.453));
	}

	@Test
	void shouldUseThePrecision() {
		assertThat(EncodedPolyline.decode("_p~iF~ps|U", 6)).containsExactly(new GeoPoint(3.85, -12.02));
	}

	@Test
	void shouldDecodeEmptyTextAsNoPoints() {
		assertThat(EncodedPolyline.decode("", 6)).isEmpty();
	}

	@Test
	void shouldRejectTextCutInTheMiddleOfAValue() {
		assertThatThrownBy(() -> EncodedPolyline.decode("_p~iF~ps|", 5)).isInstanceOf(IllegalArgumentException.class);
	}
}
