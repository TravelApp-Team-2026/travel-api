package pl.travelapi.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TooManyRequestsExceptionTest {

	@Test
	void shouldKeepWholeSecondsAndMinutes() {
		TooManyRequestsException exception = new TooManyRequestsException(Duration.ofMinutes(15));

		assertThat(exception.retryAfterSeconds()).isEqualTo(900);
		assertThat(exception.retryAfterMinutes()).isEqualTo(15);
	}

	@Test
	void shouldRoundSecondsUp() {
		assertThat(new TooManyRequestsException(Duration.ofMillis(1500)).retryAfterSeconds()).isEqualTo(2);
		assertThat(new TooManyRequestsException(Duration.ofMillis(899_500)).retryAfterSeconds()).isEqualTo(900);
	}

	@Test
	void shouldRoundMinutesUp() {
		assertThat(new TooManyRequestsException(Duration.ofSeconds(60)).retryAfterMinutes()).isEqualTo(1);
		assertThat(new TooManyRequestsException(Duration.ofSeconds(61)).retryAfterMinutes()).isEqualTo(2);
	}

	@Test
	void shouldReportAtLeastOneSecondAndOneMinute() {
		TooManyRequestsException exception = new TooManyRequestsException(Duration.ZERO);

		assertThat(exception.retryAfterSeconds()).isEqualTo(1);
		assertThat(exception.retryAfterMinutes()).isEqualTo(1);
	}
}
