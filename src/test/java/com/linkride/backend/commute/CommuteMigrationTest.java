package com.linkride.backend.commute;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;

/** Repeat schedules saved before they did anything must not start posting rides by themselves. */
@Testcontainers(disabledWithoutDocker = true)
class CommuteMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withInitScript("e2e-baseline.sql");

    @Test
    void schedulesSavedBeforeRepeatRidesExistedAreDropped() {
        DriverManagerDataSource source = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(source);
        flyway(source, "13").migrate();
        jdbc.update("INSERT INTO users (id, full_name, college_email, phone_number) "
                + "VALUES (gen_random_uuid(), 'Old', 'old@rvce.edu.in', '1')");
        jdbc.update("INSERT INTO vehicles (owner_id, number_plate, car_make, car_model, no_of_seats) "
                + "SELECT id, 'KA1', 'a', 'b', 4 FROM users");
        jdbc.update("INSERT INTO rides (driver_id, vehicle_id, pickup_name, pickup_address, pickup_point, "
                + "destination_name, destination_address, destination_point, departure_time, offered_seats, "
                + "total_seats, available_seats, status, repeat_schedule) "
                + "SELECT u.id, v.car_id, 'a', 'a', ST_GeogFromText('POINT(77 12)'), 'b', 'b', "
                + "ST_GeogFromText('POINT(77.1 12)'), now(), 3, 3, 3, 'CANCELLED', '{\"frequency\":\"DAILY\"}' "
                + "FROM users u, vehicles v");

        flyway(source, "latest").migrate();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM rides WHERE repeat_schedule IS NOT NULL",
                Integer.class)).isZero();
    }

    private static Flyway flyway(DriverManagerDataSource source, String target) {
        return Flyway.configure().dataSource(source).baselineOnMigrate(true).baselineVersion("1")
                .target(MigrationVersion.fromVersion(target)).load();
    }
}
