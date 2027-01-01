package com.linkride.backend.account;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhotoImagesTest {

    static byte[] picture(String format, int width, int height, int type) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, type), format, out);
        return out.toByteArray();
    }

    @Test
    void aClearPng_becomesAJpegOnWhite() throws IOException {
        byte[] jpeg = PhotoImages.toJpeg(picture("png", 20, 10, BufferedImage.TYPE_INT_ARGB));

        assertThat(jpeg).startsWith((byte) 0xFF, (byte) 0xD8);
        BufferedImage saved = ImageIO.read(new ByteArrayInputStream(jpeg));
        assertThat(saved.getWidth()).isEqualTo(20);
        assertThat(saved.getRGB(5, 5) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    }

    @Test
    void anythingButAJpegOrPng_isRefused() throws IOException {
        for (byte[] upload : new byte[][]{"not a photo".getBytes(), new byte[0],
                picture("gif", 10, 10, BufferedImage.TYPE_INT_RGB), new byte[]{(byte) 0xFF, (byte) 0xD8, 1, 2}}) {
            assertThatThrownBy(() -> PhotoImages.toJpeg(upload))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Choose a JPEG or PNG photo");
        }
    }

    @Test
    void aFileOver2Mb_isRefused() {
        assertThatThrownBy(() -> PhotoImages.toJpeg(new byte[2 * 1024 * 1024 + 1]))
                .hasMessage("That photo is larger than 2 MB");
    }

    /** A small file can still unpack into something that fills the server's memory. */
    @Test
    void aPictureWithEnormousSides_isRefused() throws IOException {
        byte[] huge = picture("png", 2100, 2100, BufferedImage.TYPE_BYTE_BINARY);

        assertThatThrownBy(() -> PhotoImages.toJpeg(huge))
                .hasMessage("That photo is too big. Crop it smaller and try again");
    }
}
