package com.linkride.backend.community;

import com.linkride.backend.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Entity
@Table(name = "community_groups")
public class CommunityGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "group_id", updatable = false, nullable = false)
    private UUID groupId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private GroupType type;

    /** Set for ORGANIZATION groups only. */
    @Column(name = "email_domain")
    private String emailDomain;

    @Column(name = "anchor_name", nullable = false)
    private String anchorName;

    @Column(name = "anchor_lat", nullable = false)
    private Double anchorLat;

    @Column(name = "anchor_lng", nullable = false)
    private Double anchorLng;

    /** The second place of a ROUTE group; null for every other type. */
    @Column(name = "anchor_end_name")
    private String anchorEndName;

    @Column(name = "anchor_end_lat")
    private Double anchorEndLat;

    @Column(name = "anchor_end_lng")
    private Double anchorEndLng;

    @Column(name = "official", nullable = false)
    private boolean official;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", referencedColumnName = "id", nullable = false)
    private User createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
