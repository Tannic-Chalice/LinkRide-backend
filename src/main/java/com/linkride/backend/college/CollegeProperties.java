package com.linkride.backend.college;

import com.linkride.backend.route.geometry.GeoMath;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** The one college this server runs for. */
@Data
@Component
@ConfigurationProperties(prefix = "linkride.college")
public class CollegeProperties {

    private String name = "RVCE";
    /** Sign-up is limited to this email domain. Blank allows any address. */
    private String emailDomain = "";
    private String campusName = "RVCE campus";
    private String campusAddress = "RV College of Engineering, Mysore Road, Bengaluru";
    private double campusLatitude = 12.9237;
    private double campusLongitude = 77.4987;
    /** How close to the campus one end of a ride has to be. 0 turns the rule off. */
    private double campusRadiusMeters = 1500;

    public boolean isOnCampus(double latitude, double longitude) {
        return campusRadiusMeters <= 0
                || GeoMath.haversineMeters(latitude, longitude, campusLatitude, campusLongitude) <= campusRadiusMeters;
    }
}
