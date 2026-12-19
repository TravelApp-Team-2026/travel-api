package pl.travelapi.shared.exception;

import java.util.LinkedHashMap;
import java.util.Map;

/** Request fields that are invalid (rules checked outside bean validation). Mapped to HTTP 400 with {@code fieldErrors}. */
public class InvalidRequestException extends RuntimeException {

	private final Map<String, String> fieldErrors;

	public InvalidRequestException(String field, String message) {
		this(Map.of(field, message));
	}

	public InvalidRequestException(Map<String, String> fieldErrors) {
		super(fieldErrors.values().iterator().next());
		this.fieldErrors = Map.copyOf(new LinkedHashMap<>(fieldErrors));
	}

	public String field() {
		return fieldErrors.keySet().iterator().next();
	}

	public Map<String, String> fieldErrors() {
		return fieldErrors;
	}
}
