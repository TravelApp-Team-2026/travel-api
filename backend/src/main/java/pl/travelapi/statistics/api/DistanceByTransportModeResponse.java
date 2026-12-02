package pl.travelapi.statistics.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.Map;
import pl.travelapi.trip.domain.TransportMode;

@Schema(description = "Łączny dystans odcinków według środka transportu, w km. Zawsze zawiera wszystkie 4 klucze; "
		+ "nieużywany środek transportu ma wartość 0.")
public record DistanceByTransportModeResponse(
		@JsonProperty("CAR")
		@Schema(description = "Samochód", example = "1030.00", requiredMode = Schema.RequiredMode.REQUIRED)
		BigDecimal car,

		@JsonProperty("PLANE")
		@Schema(description = "Samolot", example = "9043.00", requiredMode = Schema.RequiredMode.REQUIRED)
		BigDecimal plane,

		@JsonProperty("TRAIN")
		@Schema(description = "Pociąg", example = "1510.00", requiredMode = Schema.RequiredMode.REQUIRED)
		BigDecimal train,

		@JsonProperty("OTHER")
		@Schema(description = "Inne", example = "45.00", requiredMode = Schema.RequiredMode.REQUIRED)
		BigDecimal other) {

	public static DistanceByTransportModeResponse from(Map<TransportMode, BigDecimal> distances) {
		return new DistanceByTransportModeResponse(distances.get(TransportMode.CAR),
				distances.get(TransportMode.PLANE), distances.get(TransportMode.TRAIN),
				distances.get(TransportMode.OTHER));
	}
}
