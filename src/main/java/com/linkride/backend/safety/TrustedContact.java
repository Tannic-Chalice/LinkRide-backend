package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.util.UUID;

/** The one person a student shares trips with. Sending them a link is the app's job. */
@Data
@Entity
@Table(name = "trusted_contacts")
public class TrustedContact {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "phone", nullable = false)
    private String phone;
}
