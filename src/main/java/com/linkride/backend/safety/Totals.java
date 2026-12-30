package com.linkride.backend.safety;

/** Numbers only: nothing here names a student or a trip. */
public record Totals(long studentsSignedUp, long ridesShared, long seatsFilled) {
}
