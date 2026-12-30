package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** A college's admins. Any admin sees the list; only an owner changes it. */
@Service
@RequiredArgsConstructor
public class CollegeAdminService {

    private final AdminAccess adminAccess;
    private final CollegeAdminRepository adminRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final AdminLog adminLog;

    @Transactional(readOnly = true)
    public List<AdminSummary> list(UUID adminId) {
        return adminRepository.findByCollegeId(adminAccess.collegeOf(adminId)).stream()
                .map(row -> {
                    User user = userRepository.findById(row.getUserId()).orElseThrow();
                    return new AdminSummary(row.getUserId(), user.getFullName(), user.getCollegeEmail(),
                            row.isOwner());
                })
                .toList();
    }

    /** Makes an existing account of the owner's college an admin. */
    @Transactional
    public AdminSummary add(UUID ownerId, String email, boolean owner) {
        UUID collegeId = requireOwner(ownerId);
        User user = studentRepository
                .findByEmails(collegeId, List.of(email.trim().toLowerCase(Locale.ROOT))).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No account in your college has that email"));
        if (user.getRemovedAt() != null || user.isRestrictedAt(OffsetDateTime.now())) {
            throw conflict("That account is removed, suspended or blocked");
        }
        if (adminRepository.existsById(user.getId())) {
            throw conflict("That account is already an admin");
        }
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(user.getId());
        row.setCollegeId(collegeId);
        row.setOwner(owner);
        adminRepository.save(row);
        adminLog.record(collegeId, ownerId, AdminActionType.ADMIN_ADDED, user.getId(), user.getId(),
                owner ? "owner" : "admin");
        return new AdminSummary(user.getId(), user.getFullName(), user.getCollegeEmail(), owner);
    }

    /** Takes admin access away; the account itself stays. */
    @Transactional
    public void remove(UUID ownerId, UUID userId) {
        UUID collegeId = requireOwner(ownerId);
        CollegeAdmin row = adminRepository.findById(userId)
                .filter(a -> a.getCollegeId().equals(collegeId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Admin not found"));
        if (row.isOwner() && adminRepository.lockOwners(collegeId).size() <= 1) {
            throw conflict("A college must keep at least one owner");
        }
        adminRepository.delete(row);
        adminLog.record(collegeId, ownerId, AdminActionType.ADMIN_REMOVED, userId, userId, null);
    }

    /** The caller's college, with its owners locked so this cannot race another change to them. */
    private UUID requireOwner(UUID adminId) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        if (adminRepository.lockOwners(collegeId).stream().noneMatch(a -> a.getUserId().equals(adminId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only a college owner can change its admins");
        }
        return collegeId;
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
