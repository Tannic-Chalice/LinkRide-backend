package com.linkride.backend.college;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A named way onto campus. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Embeddable
public class CampusGate {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "lat", nullable = false)
    private double lat;

    @Column(name = "lng", nullable = false)
    private double lng;
}
