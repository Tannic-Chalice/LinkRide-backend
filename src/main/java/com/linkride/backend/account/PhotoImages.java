package com.linkride.backend.account;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

/**
 * Checks an uploaded picture by what is in it, not what it is called, and writes it out again as a plain JPEG.
 * Writing it again drops whatever was hidden in the file, such as where it was taken.
 */
final class PhotoImages {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final String TOO_LARGE = "That photo is larger than 2 MB";
    private static final String NOT_A_PHOTO = "Choose a JPEG or PNG photo";
    /** A small file can unpack into a very large picture, so the sides are checked before decoding. */
    private static final int MAX_SIDE = 2048;
    private static final Set<String> FORMATS = Set.of("jpeg", "png");

    private PhotoImages() {
    }

    /** One at a time: decoding is the memory-hungry part, and the server is small. */
    static synchronized byte[] toJpeg(byte[] upload) {
        if (upload.length > MAX_BYTES) {
            throw new IllegalArgumentException(TOO_LARGE);
        }
        try {
            BufferedImage picture = decode(upload);
            if (picture != null) {
                return jpeg(picture);
            }
        } catch (TooBig e) {
            throw new IllegalArgumentException("That photo is too big. Crop it smaller and try again");
        } catch (IOException | RuntimeException e) {
            // A damaged file can throw nearly anything; the answer is the same.
        }
        throw new IllegalArgumentException(NOT_A_PHOTO);
    }

    private static final class TooBig extends RuntimeException {
    }

    /** Null when it is not a JPEG or a PNG. */
    private static BufferedImage decode(byte[] upload) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                if (!FORMATS.contains(reader.getFormatName().toLowerCase())) {
                    return null;
                }
                reader.setInput(input);
                if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) {
                    throw new TooBig();
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static byte[] jpeg(BufferedImage picture) throws IOException {
        // JPEG has no see-through, so anything clear is painted white rather than coming out black.
        BufferedImage flat = new BufferedImage(picture.getWidth(), picture.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = flat.createGraphics();
        canvas.drawImage(picture, 0, 0, Color.WHITE, null);
        canvas.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(flat, "jpg", out);
        return out.toByteArray();
    }
}
