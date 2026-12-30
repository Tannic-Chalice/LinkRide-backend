package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.util.UUID;

/** A management account. Rows are inserted by hand; see docs/api.md. */
@Data
@Entity
@Table(name = "college_admins")
public class CollegeAdmin {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "college_id", nullable = false)
    private UUID collegeId;
}
