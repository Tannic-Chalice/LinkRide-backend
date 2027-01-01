package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.AdminAccess;
import com.linkride.backend.safety.AdminActionType;
import com.linkride.backend.safety.AdminLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/** A college admin looking at, or removing, the photo of one of their own students. */
@Service
@RequiredArgsConstructor
public class StudentPhotos {

    private final AdminAccess adminAccess;
    private final AdminLog adminLog;
    private final UserRepository users;
    private final PhotoService photos;

    public String link(UUID adminId, UUID studentId) {
        return photos.link(ownStudent(adminAccess.collegeOf(adminId), studentId));
    }

    public void remove(UUID adminId, UUID studentId) {
        UUID college = adminAccess.collegeOf(adminId);
        if (ownStudent(college, studentId).getPhotoPath() != null) {
            photos.remove(studentId);
            adminLog.record(college, adminId, AdminActionType.STUDENT_PHOTO_REMOVED, studentId, studentId, null);
        }
    }

    private User ownStudent(UUID college, UUID studentId) {
        return Optional.of(studentId)
                .filter(id -> users.existsByIdAndCollege_CollegeId(id, college))
                .flatMap(users::findById)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Student not found"));
    }
}
