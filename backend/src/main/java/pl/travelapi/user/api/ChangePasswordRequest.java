package pl.travelapi.user.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import pl.travelapi.shared.validation.MaxUtf8Bytes;

public record ChangePasswordRequest(

		@NotBlank(message = "Obecne hasło jest wymagane.")
		String currentPassword,

		@NotBlank(message = "Hasło jest wymagane.")
		@Size(min = 8, max = 64, message = "Hasło musi mieć od 8 do 64 znaków.")
		// BCrypt hashes at most 72 bytes (UTF-8); polish letters and emoji take more than one byte per character
		@MaxUtf8Bytes(value = 72, message = "Hasło jest zbyt długie. Skróć je lub użyj mniej znaków specjalnych i polskich liter.")
		String newPassword) {

	/** Keeps both passwords out of logs. */
	@Override
	public String toString() {
		return "ChangePasswordRequest[]";
	}
}
