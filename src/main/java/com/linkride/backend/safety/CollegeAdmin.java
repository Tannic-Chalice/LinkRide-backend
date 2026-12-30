package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.ColumnDefault;

import java.util.UUID;

/** A management account. A college's first one is inserted by hand; its owners add the rest. */
@Data
@Entity
@Table(name = "college_admins")
public class CollegeAdmin {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "college_id", nullable = false)
    private UUID collegeId;

    /** Owners add and remove admins. True unless said otherwise: a college's first admin is its owner. */
    @ColumnDefault("true")
    @Column(name = "is_owner", nullable = false)
    private boolean owner = true;
}
