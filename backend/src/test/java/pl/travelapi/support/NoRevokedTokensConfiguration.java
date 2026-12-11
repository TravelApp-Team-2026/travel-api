package pl.travelapi.support;

import java.util.Optional;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import pl.travelapi.shared.security.PasswordChangeLookup;

/**
 * For {@code @WebMvcTest} classes that import {@code SecurityConfig}: the token validator needs a
 * {@link PasswordChangeLookup}, and these tests have no database, so no password was ever changed.
 */
@TestConfiguration(proxyBeanMethods = false)
public class NoRevokedTokensConfiguration {

	@Bean
	PasswordChangeLookup passwordChangeLookup() {
		return userId -> Optional.empty();
	}
}
