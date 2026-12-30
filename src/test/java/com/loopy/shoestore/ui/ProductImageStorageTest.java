package com.loopy.shoestore.ui;

import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.ui.common.ProductImageStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductImageStorageTest {

    @Test
    void allBundledProductImages_loadAndRenderCleanly() {
        List<String> bundled = List.of(
                "classpath:/product-images/placeholder-shoe.svg",
                "classpath:/product-images/shoe-sport-blue.svg",
                "classpath:/product-images/shoe-sneaker-black.svg",
                "classpath:/product-images/shoe-sneaker-retro.svg",
                "classpath:/product-images/shoe-running-neon.svg",
                "classpath:/product-images/shoe-basketball-red.svg",
                "classpath:/product-images/shoe-loafer-brown.svg",
                "classpath:/product-images/shoe-boot-tan.svg",
                "classpath:/product-images/shoe-heel-rose.svg"
        );
        BufferedImage canvas = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            for (String path : bundled) {
                Icon icon = ProductImageStorage.loadThumbnail(path, 64, 64);
                assertNotNull(icon);
                assertEquals(64, icon.getIconWidth());
                assertEquals(64, icon.getIconHeight());
                icon.paintIcon(null, g2, 0, 0);
            }
        } finally {
            g2.dispose();
        }
    }

    @Test
    void saveProductImage_copiesValidPngAndRendersThumbnail(@TempDir Path tempDir) throws Exception {
        Path sourceImg = tempDir.resolve("sample-sneaker.png");
        BufferedImage img = new BufferedImage(200, 120, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(22, 119, 200));
        g.fillRect(0, 0, 200, 120);
        g.dispose();
        ImageIO.write(img, "png", sourceImg.toFile());

        Path storageDir = tempDir.resolve("stored");
        String savedPath = ProductImageStorage.saveProductImage(sourceImg, "SP008", storageDir);

        assertTrue(savedPath.contains("SP008_"));
        assertTrue(savedPath.endsWith(".png"));
        assertTrue(Files.isRegularFile(Path.of(savedPath)));

        Icon thumb = ProductImageStorage.loadThumbnail(savedPath, 44, 44);
        assertNotNull(thumb);
        assertEquals(44, thumb.getIconWidth());
        assertEquals(44, thumb.getIconHeight());
    }

    @Test
    void saveProductImage_rejectsUnsupportedExtension(@TempDir Path tempDir) throws Exception {
        Path invalid = tempDir.resolve("malware.exe");
        Files.writeString(invalid, "not an image");
        assertThrows(ValidationException.class,
                () -> ProductImageStorage.saveProductImage(invalid, "SP001", tempDir.resolve("out")));
    }
}
