package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

/** A college finding its own students. Nothing here reaches trips or locations. */
@Service
@RequiredArgsConstructor
public class StudentService {

    private final AdminAccess adminAccess;
    private final StudentRepository studentRepository;

    /** By name; {@code query} matches any part of the name or email, and may be null. */
    @Transactional(readOnly = true)
    public PageResponse<StudentSummary> list(UUID adminId, String query, int page, int size) {
        String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        Page<User> students = studentRepository.search(
                adminAccess.collegeOf(adminId), "%" + text + "%", PageResponse.request(page, size));
        return PageResponse.of(students, students.stream().map(StudentSummary::from).toList());
    }
}
