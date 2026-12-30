package com.harding.hestia.base;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;

/** Pictures for tests. */
public final class TestPictures {

    /** A TIFF header in big-endian order, with one entry: the orientation tag (0x0112), a short, whose value comes next. */
    private static final byte[] EXIF_UP_TO_ORIENTATION = {
            'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1};

    private TestPictures() {
    }

    /** A blue JPEG with a red top left quarter. */
    public static byte[] jpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, width, height);
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height / 2);
        graphics.dispose();
        return write(image, "jpeg");
    }

    /** The same picture, which says how the phone held the camera, as an EXIF orientation from 1 to 8. */
    public static byte[] jpeg(int width, int height, int orientation) {
        byte[] plain = jpeg(width, height);
        int segmentLength = 2 + EXIF_UP_TO_ORIENTATION.length + 8;
        return ByteBuffer.allocate(plain.length + 2 + segmentLength)
                .put(plain, 0, 2)
                .putShort((short) 0xFFE1).putShort((short) segmentLength)
                .put(EXIF_UP_TO_ORIENTATION).putShort((short) orientation).putShort((short) 0).putInt(0)
                .put(plain, 2, plain.length - 2)
                .array();
    }

    public static byte[] clearPng(int width, int height) {
        return write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png");
    }

    public static BufferedImage read(byte[] picture) {
        try {
            return ImageIO.read(new ByteArrayInputStream(picture));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, format, bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
