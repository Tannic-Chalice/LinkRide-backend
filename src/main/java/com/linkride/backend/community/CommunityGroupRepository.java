package com.linkride.backend.community;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CommunityGroupRepository extends JpaRepository<CommunityGroup, UUID> {

    boolean existsByTypeAndNameIgnoreCase(GroupType type, String name);

    List<CommunityGroup> findTop50ByNameContainingIgnoreCaseOrderByOfficialDescNameAsc(String query);
}
