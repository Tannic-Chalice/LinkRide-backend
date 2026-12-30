package com.linkride.backend.safety;

import com.linkride.backend.ride.Ride;

import java.util.Set;
import java.util.UUID;

/** Whether a student may be shown a ride, once it is known to be from their own college. */
public final class Visibility {

    private Visibility() {
    }

    public static boolean canSee(Set<UUID> hidden, Ride ride) {
        return !hidden.contains(ride.getDriver().getId())
                && !ride.getDriver().isRestrictedAt(ride.getDepartureTime());
    }
}
