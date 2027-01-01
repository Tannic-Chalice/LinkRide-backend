package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.AdminAccess;
import com.linkride.backend.safety.AdminActionType;
import com.linkride.backend.safety.AdminLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** A college admin looking at, or removing, the photo of one of their own students. */
@Service
@RequiredArgsConstructor
public class StudentPhotos {

    private final AdminAccess adminAccess;
    private final AdminLog adminLog;
    private final UserRepository users;
    private final PhotoService photos;

    @Transactional(readOnly = true)
    public String link(UUID adminId, UUID studentId) {
        return photos.link(ownStudent(adminAccess.collegeOf(adminId), studentId));
    }

    @Transactional
    public void remove(UUID adminId, UUID studentId) {
        UUID college = adminAccess.collegeOf(adminId);
        User student = ownStudent(college, studentId);
        if (student.getPhotoPath() != null) {
            photos.remove(student);
            adminLog.record(college, adminId, AdminActionType.STUDENT_PHOTO_REMOVED, studentId, studentId, null);
        }
    }

    private User ownStudent(UUID college, UUID studentId) {
        return users.findById(studentId)
                .filter(user -> user.getCollege() != null && user.getCollege().getCollegeId().equals(college))
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Student not found"));
    }
}
