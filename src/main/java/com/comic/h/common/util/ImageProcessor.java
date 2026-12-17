package com.comic.h.common.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class ImageProcessor {

    private static final List<String> ALLOWED_EXTENSIONS = Arrays.asList("jpg", "jpeg", "png", "gif", "webp");
    private static final float DEFAULT_WEBP_QUALITY = 0.80f;
    static final int MAX_IMAGE_WIDTH = 8000;
    static final int MAX_IMAGE_HEIGHT = 8000;
    static final long MAX_IMAGE_PIXELS = 40_000_000L;

    public boolean isAllowedImageExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return false;
        }
        String extension = filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();
        return ALLOWED_EXTENSIONS.contains(extension);
    }

    public byte[] convertToWebp(MultipartFile file) throws IOException {
        return convertToWebp(file, DEFAULT_WEBP_QUALITY);
    }

    public byte[] convertToWebp(MultipartFile file, float quality) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File upload cannot be empty");
        }

        String originalFilename = file.getOriginalFilename();
        if (!isAllowedImageExtension(originalFilename)) {
            throw new IllegalArgumentException("Invalid image file format. Allowed formats: " + ALLOWED_EXTENSIONS);
        }

        BufferedImage inputImage = readValidatedImage(file);

        if (inputImage == null) {
            throw new IllegalArgumentException("Could not read image content or unsupported image format");
        }

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("webp");
        if (!writers.hasNext()) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            boolean written = ImageIO.write(inputImage, "webp", baos);
            if (!written) {
                throw new IOException("Failed to convert image to WebP format");
            }
            return baos.toByteArray();
        }

        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);

            ImageWriteParam writeParam = writer.getDefaultWriteParam();
            if (writeParam.canWriteCompressed()) {
                writeParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                writeParam.setCompressionType(writeParam.getCompressionTypes()[0]);
                writeParam.setCompressionQuality(Math.max(0.1f, Math.min(quality, 1.0f)));
            }

            writer.write(null, new IIOImage(inputImage, null, null), writeParam);
            ios.flush();
            return baos.toByteArray();
        } finally {
            writer.dispose();
        }
    }

    private BufferedImage readValidatedImage(MultipartFile file) throws IOException {
        try (InputStream inputStream = file.getInputStream();
             ImageInputStream imageInputStream = ImageIO.createImageInputStream(inputStream)) {
            if (imageInputStream == null) {
                throw new IllegalArgumentException("Could not read image content or unsupported image format");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInputStream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Could not read image content or unsupported image format");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(imageInputStream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0) {
                    throw new IllegalArgumentException("Invalid image dimensions");
                }
                if (width > MAX_IMAGE_WIDTH
                        || height > MAX_IMAGE_HEIGHT
                        || (long) width * height > MAX_IMAGE_PIXELS) {
                    throw new IllegalArgumentException(String.format(
                            "Image dimensions (%dx%d) exceed maximum allowed (%dx%d or %d MP)",
                            width, height, MAX_IMAGE_WIDTH, MAX_IMAGE_HEIGHT, MAX_IMAGE_PIXELS / 1_000_000));
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }
}
