package com.linkride.backend.college;

import com.linkride.backend.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** The wall around a college: everything a student can reach is found through their college. */
public final class CollegeAccess {

    private CollegeAccess() {
    }

    public static UUID collegeIdOf(User user) {
        if (user.getCollege() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is not linked to a college");
        }
        return user.getCollege().getCollegeId();
    }
}
