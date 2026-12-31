package com.linkride.backend.college;

import com.linkride.backend.exception.AccountPausedException;
import com.linkride.backend.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The wall around a college: everything a student can reach is found through their college. */
public final class CollegeAccess {

    private CollegeAccess() {
    }

    /**
     * For anything that reaches other students: also refuses blocked and suspended accounts, colleges whose
     * licence has ended, and staff where the college has not let them in.
     */
    public static UUID collegeIdOf(User user) {
        UUID collegeId = requireCollege(user);
        // Their requests are refused at the door; this stops what the server does for them, like repeat rides.
        if (user.getRemovedAt() != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your college has removed your access");
        }
        if (user.getCollege().licenceHasEnded()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your college's LinkRide licence has ended");
        }
        if (user.isStaff() && !user.getCollege().isStaffAllowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Your college has not opened LinkRide to staff and faculty");
        }
        if (user.isBlocked()) {
            throw new AccountPausedException("Your account has been blocked by your college");
        }
        if (user.isRestrictedAt(OffsetDateTime.now())) {
            throw new AccountPausedException(
                    "Your account is suspended until " + user.getSuspendedUntil());
        }
        return collegeId;
    }

    /** For what a suspended student may still do: log in, read their history, file a report. */
    public static UUID requireCollege(User user) {
        if (user.getCollege() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is not linked to a college");
        }
        return user.getCollege().getCollegeId();
    }
}
