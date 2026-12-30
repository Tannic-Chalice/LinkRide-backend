package com.linkride.backend.college;

import com.linkride.backend.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The wall around a college: everything a student can reach is found through their college. */
public final class CollegeAccess {

    private CollegeAccess() {
    }

    /** For anything that reaches other students: also refuses blocked and suspended accounts. */
    public static UUID collegeIdOf(User user) {
        UUID collegeId = requireCollege(user);
        if (user.isBlocked()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account has been blocked by your college");
        }
        if (user.isRestrictedAt(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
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
