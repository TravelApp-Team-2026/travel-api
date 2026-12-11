package pl.travelapi.auth.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import pl.travelapi.shared.security.AttemptRule;

/**
 * Limits of login and registration attempts ({@code app.auth.limits.*}).
 *
 * @param loginPerAccount failed logins for one e-mail from one IP address
 * @param loginPerIp failed logins from one IP address, whatever the e-mail
 * @param registrationPerIp registration attempts (successful or not) from one IP address
 * @param passwordChangePerUser wrong current passwords when changing the password, counted per user
 * @param maxTrackedKeys how many e-mails and addresses are remembered at once, so fake ones cannot fill the memory
 */
@ConfigurationProperties("app.auth.limits")
public record AuthLimitProperties(
		AttemptRule loginPerAccount,
		AttemptRule loginPerIp,
		AttemptRule registrationPerIp,
		AttemptRule passwordChangePerUser,
		int maxTrackedKeys) {

	public AuthLimitProperties {
		if (loginPerAccount == null || loginPerIp == null || registrationPerIp == null || passwordChangePerUser == null) {
			throw new IllegalStateException(
					"app.auth.limits.login-per-account, login-per-ip, registration-per-ip and password-change-per-user must be set.");
		}
		if (maxTrackedKeys <= 0) {
			throw new IllegalStateException("app.auth.limits.max-tracked-keys must be positive.");
		}
	}
}
