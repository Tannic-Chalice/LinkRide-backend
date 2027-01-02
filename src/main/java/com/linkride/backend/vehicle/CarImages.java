package com.linkride.backend.vehicle;

import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Where the picture of a make and model is in the S3 bucket. The file names follow no one pattern, and S3 is
 * strict about every letter, so each is listed as it was uploaded. Add a line here when a picture is added.
 */
final class CarImages {

    private static final String BASE_URL = "https://car-imagery-linkride.s3.eu-north-1.amazonaws.com/";

    private static final List<String> FILES = List.of(
            "Honda/Honda Amaze.png",
            "Honda/Honda City.png",
            "Honda/Honda Civic.png",
            "Honda/Honda Elevate.png",
            "Honda/Honda Jazz.png",
            "Hyundai/Hyundai Accent.png",
            "Hyundai/Hyundai Alcazar.png",
            "Hyundai/Hyundai Creta.png",
            "Hyundai/Hyundai Eon.png",
            "Hyundai/Hyundai Exter.png",
            "Hyundai/Hyundai I10 NIOS.png",
            "Hyundai/Hyundai I10 Verna.png",
            "Hyundai/Hyundai I20.png",
            "Hyundai/Hyundai Santro.png",
            "Hyundai/Hyundai Tucson.png",
            "Hyundai/Hyundai Venue.png",
            "Mahindra/Mahendra Bolero.png",
            "Mahindra/Mahendra KUV100.png",
            "Mahindra/Mahendra Scorpio.png",
            "Mahindra/Mahendra Thar.png",
            "Mahindra/Mahendra TUV300.png",
            "Mahindra/Mahendra XUV3XO.png",
            "Mahindra/Mahendra XUV500.png",
            "Mahindra/Mahendra XUV700.png",
            "Maruthi Suzuki/Maruthi-Suzuki-Alto-800.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Alto-K10.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Baleno.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Ertiga.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Swift-Old.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Swift.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Vitara-Brezza.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Wagon-R.jpg",
            "Maruthi Suzuki/Maruthi-Suzuki-Eeco.png",
            "Maruthi Suzuki/Maruthi-Suzuki-SPresso.png",
            "Maruthi Suzuki/Maruti-Suzuki-Celerio.jpg",
            "Maruthi Suzuki/Maruti-Suzuki-Dzire.jpg",
            "Maruthi Suzuki/Maruti-Suzuki-Fronx.jpg",
            "Maruthi Suzuki/Maruti-Suzuki-Grand-Vitara.jpg",
            "Maruthi Suzuki/Maruti-Suzuki-Ignis.jpg",
            "Maruthi Suzuki/Maruti-Suzuki-Ciaz.png",
            "Maruthi Suzuki/Maruti-Suzuki-Invicto.png",
            "Maruthi Suzuki/Maruti-Suzuki-Jimny.png",
            "Maruthi Suzuki/Maruti-Suzuki-Maruthi 800.png",
            "Maruthi Suzuki/Maruti-Suzuki-Omni.png",
            "Maruthi Suzuki/Maruti-Suzuki-Victoris.png",
            "Tata/Tata Altroz.png",
            "Tata/Tata Curvv.png",
            "Tata/Tata Harrier.png",
            "Tata/Tata Nexon.png",
            "Tata/Tata Punch.png",
            "Tata/Tata Safari.png",
            "Tata/Tata Sierra.png",
            "Tata/Tata Tiago.png",
            "Tata/Tata Tigor.png",
            "Toyota/Toyota Camary.png",
            "Toyota/Toyota Etios.png",
            "Toyota/Toyota Fortuner.png",
            "Toyota/Toyota Innova Crysta.png",
            "Toyota/Toyota Innova Hycross.png",
            "Toyota/Toyota Rumion.png",
            "Toyota/Toyota Urban Cruiser Hyryder.png");

    private static final Map<String, String> BY_CAR = new HashMap<>();

    static {
        for (String file : FILES) {
            String name = file.substring(file.indexOf('/') + 1, file.lastIndexOf('.'));
            BY_CAR.put(plain(name), file);
        }
        // Names people pick that differ from the file's.
        alias("Hyundai Grand i10", "Hyundai I10 NIOS");
        alias("Hyundai Verna", "Hyundai I10 Verna");
        alias("Maruti Suzuki Alto", "Maruti Suzuki Alto K10");
        alias("Maruti Suzuki Brezza", "Maruti Suzuki Vitara Brezza");
        alias("Toyota Innova", "Toyota Innova Crysta");
        alias("Toyota Camry", "Toyota Camary");
    }

    private CarImages() {
    }

    /** Null when there is no picture of this car. */
    static String urlFor(String make, String model) {
        String file = BY_CAR.get(plain(make + model));
        return file == null ? null : BASE_URL + UriUtils.encodePath(file, StandardCharsets.UTF_8);
    }

    private static void alias(String car, String filed) {
        BY_CAR.put(plain(car), BY_CAR.get(plain(filed)));
    }

    // Ignores case, spaces, hyphens and the two spellings used in the file names.
    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "")
                .replace("maruthi", "maruti").replace("mahendra", "mahindra");
    }
}
