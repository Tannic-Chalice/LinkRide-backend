package com.linkride.backend.community;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {

    Optional<GroupMember> findByGroup_GroupIdAndUser_Id(UUID groupId, UUID userId);

    List<GroupMember> findByGroup_GroupIdAndStatusOrderByJoinedAtAsc(UUID groupId, MemberStatus status);

    List<GroupMember> findByUser_IdOrderByJoinedAtAsc(UUID userId);
}
