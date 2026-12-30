package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import com.linkride.backend.ride.Ride;

import java.util.Set;
import java.util.UUID;

/** Whether a student may be shown a ride, once it is known to be from their own college. */
public final class Visibility {

    private Visibility() {
    }

    /**
     * @param hidden       people the viewer never sees again
     * @param hiddenRides  rides one of those people is riding on as a passenger
     */
    public static boolean canSee(Set<UUID> hidden, Set<UUID> hiddenRides, User viewer, Ride ride) {
        return !hidden.contains(ride.getDriver().getId())
                && !hiddenRides.contains(ride.getRideId())
                && !ride.getDriver().isRestrictedAt(ride.getDepartureTime())
                && ride.getDriver().getRemovedAt() == null
                && ride.getDriver().getDeletedAt() == null
                && genderAllows(viewer, ride);
    }

    /** A same-gender ride is closed to anyone whose gender differs or is unknown. */
    public static boolean genderAllows(User rider, Ride ride) {
        if (!ride.isSameGenderOnly()) {
            return true;
        }
        String driver = ride.getDriver().getGender();
        return driver != null && driver.equalsIgnoreCase(rider.getGender());
    }
}
