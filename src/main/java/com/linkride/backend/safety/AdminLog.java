package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Who did what. Call {@link #record} from inside the transaction that makes the change. */
@Service
@RequiredArgsConstructor
public class AdminLog {

    private static final int MAX_DETAIL = 1000;

    private final AdminActionRepository actionRepository;
    private final UserRepository userRepository;
    private final AdminAccess adminAccess;

    /** {@code targetId}, {@code subjectId} and {@code detail} may be null. */
    @Transactional
    public void record(UUID collegeId, UUID adminId, AdminActionType action, UUID targetId, UUID subjectId,
                       String detail) {
        AdminAction entry = new AdminAction();
        entry.setCollegeId(collegeId);
        entry.setAdminId(adminId);
        entry.setAction(action);
        entry.setTargetId(targetId);
        entry.setSubjectId(subjectId);
        entry.setDetail(detail == null || detail.length() <= MAX_DETAIL ? detail : detail.substring(0, MAX_DETAIL));
        actionRepository.save(entry);
    }

    /** The admin's own college's log, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<LogEntry> read(UUID adminId, int page, int size) {
        Page<AdminAction> actions = actionRepository.findByCollegeIdOrderByCreatedAtDescActionIdAsc(
                adminAccess.collegeOf(adminId), PageResponse.request(page, size));
        Map<UUID, String> names = userRepository.findAllById(actions.stream()
                        .flatMap(a -> Stream.of(a.getAdminId(), a.getSubjectId()))
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList())
                .stream()
                .collect(Collectors.toMap(User::getId, User::getFullName));
        List<LogEntry> entries = actions.stream()
                .map(a -> new LogEntry(a.getActionId(), a.getAction(), a.getAdminId(), names.get(a.getAdminId()),
                        a.getTargetId(), a.getSubjectId(),
                        a.getSubjectId() == null ? null : names.get(a.getSubjectId()),
                        a.getDetail(), a.getCreatedAt()))
                .toList();
        return PageResponse.of(actions, entries);
    }
}
