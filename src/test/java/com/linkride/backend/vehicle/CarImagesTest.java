package com.linkride.backend.vehicle;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CarImagesTest {

    private static final String BASE = "https://car-imagery-linkride.s3.eu-north-1.amazonaws.com/";

    @Test
    void findsTheFileHoweverItWasSpelt() {
        assertThat(CarImages.urlFor("Maruti Suzuki", "Swift"))
                .isEqualTo(BASE + "Maruthi%20Suzuki/Maruthi-Suzuki-Swift.jpg");
        assertThat(CarImages.urlFor("maruti suzuki", "WagonR"))
                .isEqualTo(BASE + "Maruthi%20Suzuki/Maruthi-Suzuki-Wagon-R.jpg");
        assertThat(CarImages.urlFor("Mahindra", "Thar")).isEqualTo(BASE + "Mahindra/Mahendra%20Thar.png");
        assertThat(CarImages.urlFor("Hyundai", "i20")).isEqualTo(BASE + "Hyundai/Hyundai%20I20.png");
        assertThat(CarImages.urlFor("Hyundai", "Grand i10")).isEqualTo(BASE + "Hyundai/Hyundai%20I10%20NIOS.png");
    }

    @Test
    void hasNothingForACarWithoutAPicture() {
        assertThat(CarImages.urlFor("Kia", "Seltos")).isNull();
    }
}
