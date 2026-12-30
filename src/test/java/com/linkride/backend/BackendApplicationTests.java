package com.linkride.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * The application starts. Always against a throwaway database: without one this would connect to the
 * configured Supabase database and migrate it. Skips itself when Docker is not available.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
		"linkride.routing.provider=synthetic",
		"linkride.notifications.push-provider=logging",
		"linkride.devtools.enabled=false",
		"SUPABASE_DB_PASSWORD=unused",
		"SUPABASE_JWT_SECRET=unused",
		"SUPABASE_URL=http://localhost:1",
		"SUPABASE_PUBLISHABLE_KEY=unused",
		"GOOGLE_MAPS_API_KEY=unused",
		"MONGO_URI=mongodb://localhost:1/unused"
})
class BackendApplicationTests {

	@Container
	@ServiceConnection
	static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
			DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
			.withInitScript("e2e-baseline.sql");

	@Test
	void contextLoads() {
	}

}
