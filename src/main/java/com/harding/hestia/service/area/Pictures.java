package com.harding.hestia.service.area;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** The agent's drawings, as Hestia stores them: a PNG at most MAX_WIDTH pixels wide that keeps its clear background. */
final class Pictures {

    static final int MAX_UPLOAD_BYTES = 8_000_000;
    static final int MAX_WIDTH = 640;

    private Pictures() {
    }

    static byte[] pngOf(byte[] upload) {
        try {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(scaled(read(upload)), "png", png);
            return png.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the picture", e);
        }
    }

    static BufferedImage read(byte[] upload) {
        if (upload == null || upload.length == 0) {
            throw new IllegalArgumentException("The picture is empty.");
        }
        if (upload.length > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("The picture is larger than " + MAX_UPLOAD_BYTES + " bytes.");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(upload));
            if (image == null) {
                throw new IllegalArgumentException("The picture is not a PNG or JPEG image.");
            }
            return image;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the picture", e);
        }
    }

    private static BufferedImage scaled(BufferedImage image) {
        if (image.getWidth() <= MAX_WIDTH && image.getType() == BufferedImage.TYPE_INT_ARGB) {
            return image;
        }
        int width = Math.min(MAX_WIDTH, image.getWidth());
        int height = Math.max(1, Math.round(image.getHeight() * (width / (float) image.getWidth())));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.drawImage(image.getScaledInstance(width, height, Image.SCALE_SMOOTH), 0, 0, null);
        graphics.dispose();
        return scaled;
    }
}
