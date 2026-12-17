package pl.travelapi.support;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full application with MockMvc and a real PostgreSQL (Testcontainers).
 * <p>
 * Every integration test uses exactly this annotation, so Spring builds the context once and all test
 * classes share it, together with one database container. Do not add other context settings
 * ({@code @MockitoBean}, {@code @TestPropertySource}, extra {@code @Import}) to a single test class:
 * that creates a second context and a second container. Tests share the database, so each class
 * removes its own data in {@code @AfterEach}.
 * <p>
 * The only exception is {@code AuthLimitsIntegrationTest}: it needs low attempt limits and a clock the test
 * can move, so it deliberately gets its own context (and its own container).
 * <p>
 * Car and train routes come from stubs instead of the routing servers (see {@link StubRoutingConfiguration}).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresTestcontainersConfiguration.class, StubRoutingConfiguration.class })
public @interface IntegrationTest {
}
