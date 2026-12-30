package com.linkride.backend.college;

import com.linkride.backend.location.GeoPointDto;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CampusRuleTest {

    private static final double LAT = 12.9232;
    private static final double LNG = 77.50065;
    /** Degrees of latitude in one metre. */
    private static final double METRE = 1 / 111_195.0;

    private final CampusRule rule = new CampusRule(800);

    private static College college() {
        College college = new College();
        college.setCampusLat(LAT);
        college.setCampusLng(LNG);
        return college;
    }

    private static GeoPointDto metresNorthOfCampus(double metres) {
        GeoPointDto point = new GeoPointDto();
        point.setLatitude(LAT + metres * METRE);
        point.setLongitude(LNG);
        return point;
    }

    private final GeoPointDto campus = metresNorthOfCampus(0);
    private final GeoPointDto home = metresNorthOfCampus(5_000);

    @Test
    void rideEndingOnCampus_isToCampus() {
        assertThat(rule.directionOf(college(), home, campus)).contains(Direction.TO_CAMPUS);
    }

    @Test
    void rideStartingOnCampus_isFromCampus() {
        assertThat(rule.directionOf(college(), campus, home)).contains(Direction.FROM_CAMPUS);
    }

    @Test
    void rideTouchingCampusAtNeitherEnd_hasNoDirection() {
        assertThat(rule.directionOf(college(), home, metresNorthOfCampus(9_000))).isEmpty();
    }

    @Test
    void rideInsideCampus_hasNoDirection() {
        assertThat(rule.directionOf(college(), campus, metresNorthOfCampus(100))).isEmpty();
    }

    @Test
    void radiusIsTheBoundary() {
        assertThat(rule.directionOf(college(), home, metresNorthOfCampus(790))).contains(Direction.TO_CAMPUS);
        assertThat(rule.directionOf(college(), home, metresNorthOfCampus(810))).isEmpty();
    }

    @Test
    void aGateCountsAsCampus_andSoStillDoesTheCampusPoint() {
        College college = college();
        college.getGates().add(new CampusGate("North", LAT + 3_000 * METRE, LNG));

        assertThat(rule.directionOf(college, home, metresNorthOfCampus(3_100))).contains(Direction.TO_CAMPUS);
        assertThat(rule.directionOf(college, home, campus)).contains(Direction.TO_CAMPUS);
    }

    @Test
    void theCollegesOwnRadiusReplacesTheDefault() {
        College college = college();
        college.setCampusRadiusMeters(200.0);

        assertThat(rule.directionOf(college, home, metresNorthOfCampus(500))).isEmpty();
        assertThat(rule.directionOf(college, home, metresNorthOfCampus(190))).contains(Direction.TO_CAMPUS);
    }
}
