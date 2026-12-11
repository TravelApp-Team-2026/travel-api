package pl.travelapi.auth.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pl.travelapi.auth.application.AuthService;

@Tag(name = "Auth", description = "Rejestracja i logowanie")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@Operation(
			summary = "Rejestracja nowego użytkownika",
			description = "Tworzy konto. E-mail jest zapisywany małymi literami, hasło jako hash BCrypt. "
					+ "Hasło: 8-64 znaki (i maksymalnie 72 bajty w UTF-8). "
					+ "Limit: 10 prób rejestracji z jednego adresu IP na godzinę (udanych i nieudanych), "
					+ "potem 429. Zajęty e-mail daje 409 z neutralnym komunikatem, więc to limit prób, "
					+ "a nie ukrywanie istnienia konta, chroni przed wyszukiwaniem zarejestrowanych adresów.")
	@ApiResponse(responseCode = "201", description = "Konto utworzone (odpowiedź nie zawiera hasła ani hasha)")
	@ApiResponse(
			responseCode = "400",
			description = "Błędy walidacji; komunikaty dla poszczególnych pól w `fieldErrors`",
			content = @Content(
					mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "about:blank",
							  "title": "Nieprawidłowe żądanie",
							  "status": 400,
							  "detail": "Przesłane dane są nieprawidłowe.",
							  "instance": "/api/v1/auth/register",
							  "fieldErrors": { "email": "Podaj poprawny adres e-mail." }
							}
							""")))
	@ApiResponse(
			responseCode = "409",
			description = "Nie udało się utworzyć konta (e-mail jest już zarejestrowany); komunikat jest neutralny",
			content = @Content(
					mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "about:blank",
							  "title": "Konflikt",
							  "status": 409,
							  "detail": "Nie udało się utworzyć konta. Jeśli masz już konto, zaloguj się.",
							  "instance": "/api/v1/auth/register"
							}
							""")))
	@ApiResponse(
			responseCode = "429",
			description = "Zbyt wiele prób rejestracji z tego adresu IP; nagłówek `Retry-After` podaje liczbę sekund",
			headers = @Header(
					name = "Retry-After",
					description = "Po ilu sekundach można spróbować ponownie (liczba całkowita)",
					schema = @Schema(type = "integer")),
			content = @Content(
					mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "about:blank",
							  "title": "Zbyt wiele prób",
							  "status": 429,
							  "detail": "Zbyt wiele prób. Spróbuj ponownie za 60 min.",
							  "instance": "/api/v1/auth/register"
							}
							""")))
	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	public RegisterResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
		return RegisterResponse.from(authService.register(
				request.email(), request.password(), request.displayName(), httpRequest.getRemoteAddr()));
	}

	@Operation(
			summary = "Logowanie",
			description = "Zwraca token JWT do nagłówka `Authorization: Bearer <token>` oraz dane użytkownika. "
					+ "Nieznany e-mail i błędne hasło dają ten sam błąd 401. "
					+ "Limity (okno 15 minut): 5 błędnych prób dla jednej pary e-mail + adres IP i 20 błędnych "
					+ "prób z jednego adresu IP; po przekroczeniu każda próba (także z poprawnym hasłem) daje 429 "
					+ "przez 15 minut. Udane logowanie zeruje licznik pary e-mail + adres IP.")
	@ApiResponse(responseCode = "200", description = "Zalogowano")
	@ApiResponse(
			responseCode = "400",
			description = "Brak e-maila lub hasła; komunikaty w `fieldErrors`",
			content = @Content(mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class)))
	@ApiResponse(
			responseCode = "401",
			description = "Nieprawidłowy e-mail lub hasło",
			content = @Content(
					mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "about:blank",
							  "title": "Brak autoryzacji",
							  "status": 401,
							  "detail": "Nieprawidłowy e-mail lub hasło",
							  "instance": "/api/v1/auth/login"
							}
							""")))
	@ApiResponse(
			responseCode = "429",
			description = "Zbyt wiele błędnych prób logowania; nagłówek `Retry-After` podaje liczbę sekund",
			headers = @Header(
					name = "Retry-After",
					description = "Po ilu sekundach można spróbować ponownie (liczba całkowita)",
					schema = @Schema(type = "integer")),
			content = @Content(
					mediaType = "application/problem+json",
					schema = @Schema(implementation = ProblemDetail.class),
					examples = @ExampleObject(value = """
							{
							  "type": "about:blank",
							  "title": "Zbyt wiele prób",
							  "status": 429,
							  "detail": "Zbyt wiele prób. Spróbuj ponownie za 15 min.",
							  "instance": "/api/v1/auth/login"
							}
							""")))
	@PostMapping("/login")
	public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
		return LoginResponse.from(authService.login(request.email(), request.password(), httpRequest.getRemoteAddr()));
	}
}
