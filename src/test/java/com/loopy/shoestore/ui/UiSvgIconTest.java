package com.loopy.shoestore.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.loopy.shoestore.ui.common.UiUtils;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiSvgIconTest {

    @Test
    void allBundledSvgIcons_loadAndRenderWithoutErrors() throws Exception {
        Path svgDir = Path.of("src", "main", "resources", "svg");
        assertTrue(Files.isDirectory(svgDir), "SVG icon directory must exist");

        List<Path> svgFiles;
        try (Stream<Path> walk = Files.list(svgDir)) {
            svgFiles = walk.filter(p -> p.toString().endsWith(".svg")).toList();
        }
        assertFalse(svgFiles.isEmpty(), "Must contain bundled SVG vector icons");

        BufferedImage canvas = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            for (Path svg : svgFiles) {
                String name = svg.getFileName().toString().replace(".svg", "");
                FlatSVGIcon icon = UiUtils.svgIcon(name, 34);
                assertNotNull(icon, "Icon should load: " + name);
                assertTrue(icon.hasFound(), "SVG resource must be found on classpath: " + name);
                assertTrue(icon.getIconWidth() == 34 && icon.getIconHeight() == 34,
                        "SVG icon must match requested HiDPI size: " + name);
                icon.paintIcon(null, g2, 0, 0);
            }
        } finally {
            g2.dispose();
        }
    }
}
