package com.harding.hestia.service.chat;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.harding.hestia.base.TestPictures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhotoTest {

    private static final byte[] WEBP = Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");

    @Test
    void aLargePhotoGetsSmallerAndKeepsItsShape() {
        BufferedImage kept = kept(TestPictures.jpeg(4000, 3000));

        assertThat(kept.getWidth()).isEqualTo(2000);
        assertThat(kept.getHeight()).isEqualTo(1500);
    }

    @Test
    void aSmallPictureKeepsItsSize() {
        BufferedImage kept = kept(TestPictures.jpeg(300, 200));

        assertThat(kept.getWidth()).isEqualTo(300);
        assertThat(kept.getHeight()).isEqualTo(200);
    }

    /** The red quarter starts at the top left. Each orientation says where the camera's top left really was. */
    @ParameterizedTest
    @CsvSource({
            "1, LEFT, TOP, 80, 40", "2, RIGHT, TOP, 80, 40", "3, RIGHT, BOTTOM, 80, 40", "4, LEFT, BOTTOM, 80, 40",
            "5, LEFT, TOP, 40, 80", "6, RIGHT, TOP, 40, 80", "7, RIGHT, BOTTOM, 40, 80", "8, LEFT, BOTTOM, 40, 80"})
    void aPhotoTurnsTheRightWayUp(int orientation, String side, String end, int width, int height) {
        BufferedImage kept = kept(TestPictures.jpeg(80, 40, orientation));

        assertThat(kept.getWidth()).isEqualTo(width);
        assertThat(kept.getHeight()).isEqualTo(height);
        int x = side.equals("LEFT") ? width / 4 : width * 3 / 4;
        int y = end.equals("TOP") ? height / 4 : height * 3 / 4;
        assertThat(isRed(kept, x, y)).isTrue();
        assertThat(isRed(kept, width - 1 - x, height - 1 - y)).isFalse();
    }

    @Test
    void theKeptPhotoHasNoneOfTheCamerasMetadata() throws Exception {
        byte[] kept = Photo.of(TestPictures.jpeg(80, 40, 6)).jpeg();

        assertThat(ImageMetadataReader.readMetadata(new ByteArrayInputStream(kept))
                .getFirstDirectoryOfType(ExifIFD0Directory.class)).isNull();
    }

    @Test
    void aClearBackgroundBecomesWhite() {
        BufferedImage kept = kept(TestPictures.clearPng(20, 20));

        assertThat(new Color(kept.getRGB(10, 10))).isEqualTo(Color.WHITE);
    }

    @Test
    void aWebpPictureBecomesAJpeg() {
        assertThat(kept(WEBP).getWidth()).isEqualTo(1);
    }

    @Test
    void aFileThatIsNoPictureIsRefused() {
        assertThatThrownBy(() -> Photo.of("not a picture".getBytes()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Use a JPEG or a PNG");
    }

    private static BufferedImage kept(byte[] upload) {
        return TestPictures.read(Photo.of(upload).jpeg());
    }

    private static boolean isRed(BufferedImage image, int x, int y) {
        Color color = new Color(image.getRGB(x, y));
        return color.getRed() > 150 && color.getBlue() < 100;
    }
}
