package com.linkride.backend.commute;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Days, in India and both included, on which a schedule makes no rides. */
@Data
@Entity
@Table(name = "schedule_pauses")
public class SchedulePause {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "pause_id", updatable = false, nullable = false)
    private UUID pauseId;

    @Column(name = "series_ride_id", nullable = false)
    private UUID seriesRideId;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    public boolean covers(LocalDate date) {
        return !date.isBefore(fromDate) && !date.isAfter(toDate);
    }
}
