package com.comic.h.common.util;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ImageProcessorTest {

    private ImageProcessor imageProcessor;

    @BeforeEach
    void setUp() {
        imageProcessor = new ImageProcessor();
    }

    @Test
    @DisplayName("Should reject pixel bomb PNG whose header dimensions exceed limit before decoding")
    void convertToWebp_PixelBombPng_ThrowsIllegalArgumentException() {
        byte[] pixelBombPng = createMinimalPngHeader(10000, 10000);
        MockMultipartFile file = new MockMultipartFile(
                "image", "bomb.png", "image/png", pixelBombPng);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> imageProcessor.convertToWebp(file)
        );
        assertTrue(ex.getMessage().contains("exceed maximum allowed"));
    }

    @Test
    @DisplayName("Should convert a valid small PNG image to WebP bytes")
    void convertToWebp_ValidSmallPng_ReturnsBytes() throws IOException {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, "png", baos));

        MockMultipartFile file = new MockMultipartFile(
                "image", "valid.png", "image/png", baos.toByteArray());

        byte[] result = imageProcessor.convertToWebp(file);
        assertNotNull(result);
        assertTrue(result.length > 0);
    }

    private byte[] createMinimalPngHeader(int width, int height) {
        byte[] signature = new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        };
        ByteBuffer ihdrData = ByteBuffer.allocate(13);
        ihdrData.putInt(width);
        ihdrData.putInt(height);
        ihdrData.put((byte) 8); // bit depth
        ihdrData.put((byte) 2); // color type RGB
        ihdrData.put((byte) 0); // compression
        ihdrData.put((byte) 0); // filter
        ihdrData.put((byte) 0); // interlace

        byte[] ihdrTypeAndData = new byte[4 + 13];
        System.arraycopy(new byte[] { 'I', 'H', 'D', 'R' }, 0, ihdrTypeAndData, 0, 4);
        System.arraycopy(ihdrData.array(), 0, ihdrTypeAndData, 4, 13);

        CRC32 crc = new CRC32();
        crc.update(ihdrTypeAndData);

        ByteBuffer png = ByteBuffer.allocate(signature.length + 4 + ihdrTypeAndData.length + 4);
        png.put(signature);
        png.putInt(13);
        png.put(ihdrTypeAndData);
        png.putInt((int) crc.getValue());
        return png.array();
    }
}
