package com.loopy.shoestore.ui.common;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.ui.theme.ThemeManager;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages product image storage and HiDPI aspect-ratio-preserving thumbnail rendering:
 * - Saves user-uploaded photos (PNG/JPG/JPEG/WEBP/GIF, <= 5 MB) into portable {@code data/images/products/}
 * - Supports bundled demo visuals ({@code classpath:/product-images/...}) and clean placeholder fallback
 */
public final class ProductImageStorage {

    public static final String PLACEHOLDER_PATH = "classpath:/product-images/placeholder-shoe.svg";
    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("png", "jpg", "jpeg", "webp", "gif");

    private static final Path DEFAULT_STORAGE_DIR = Path.of("data", "images", "products");
    private static final Map<String, Icon> THUMB_CACHE = new ConcurrentHashMap<>();

    private ProductImageStorage() {
    }

    /**
     * Validates and copies a user-selected image into {@code data/images/products/},
     * returning a clean portable relative path stored in {@code products.image_path}.
     */
    public static String saveProductImage(Path sourceFile, String productCode) {
        return saveProductImage(sourceFile, productCode, DEFAULT_STORAGE_DIR);
    }

    public static String saveProductImage(Path sourceFile, String productCode, Path storageDir) {
        if (sourceFile == null || !Files.isRegularFile(sourceFile)) {
            throw new ValidationException("Tệp hình ảnh không tồn tại.");
        }
        String fileName = sourceFile.getFileName().toString();
        String ext = extractExtension(fileName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new ValidationException("Chỉ hỗ trợ định dạng ảnh PNG, JPG, JPEG, WEBP hoặc GIF.");
        }
        try {
            long size = Files.size(sourceFile);
            if (size <= 0 || size > MAX_FILE_SIZE_BYTES) {
                throw new ValidationException("Kích thước hình ảnh phải nhỏ hơn hoặc bằng 5 MB.");
            }
            // Validate raster readability (except SVG if ever passed)
            BufferedImage probe = ImageIO.read(sourceFile.toFile());
            if (probe == null) {
                throw new ValidationException("Không thể đọc dữ liệu ảnh. Vui lòng chọn tệp hình ảnh hợp lệ.");
            }

            Files.createDirectories(storageDir);
            String safePrefix = (productCode == null || productCode.isBlank())
                    ? "PROD"
                    : productCode.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_-]", "");
            String uniqueName = safePrefix + "_" + UUID.randomUUID().toString().substring(0, 8) + "." + ext;
            Path target = storageDir.resolve(uniqueName);
            Files.copy(sourceFile, target, StandardCopyOption.REPLACE_EXISTING);

            String normalized = target.toString().replace('\\', '/');
            evictCache(normalized);
            return normalized;
        } catch (ValidationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BusinessException("Không thể lưu hình ảnh sản phẩm: " + ex.getMessage(), ex);
        }
    }

    /**
     * Loads a crisp cached thumbnail preserving aspect ratio (supports classpath SVGs/PNGs and local files).
     */
    public static Icon loadThumbnail(String imagePath, int width, int height) {
        String effective = (imagePath == null || imagePath.isBlank()) ? PLACEHOLDER_PATH : imagePath.trim();
        String cacheKey = effective + "@" + width + "x" + height;
        return THUMB_CACHE.computeIfAbsent(cacheKey, k -> loadUncached(effective, width, height));
    }

    public static void evictCache(String imagePath) {
        if (imagePath == null) return;
        THUMB_CACHE.keySet().removeIf(k -> k.startsWith(imagePath + "@"));
    }

    public static Path chooseImageFile(Component parent) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Chọn hình ảnh sản phẩm giày");
        chooser.setFileFilter(new FileNameExtensionFilter("Hình ảnh (*.png, *.jpg, *.jpeg, *.webp)", "png", "jpg", "jpeg", "webp"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        return chooser.getSelectedFile().toPath();
    }

    private static Icon loadUncached(String path, int width, int height) {
        try {
            if (path.startsWith("classpath:")) {
                String resPath = path.substring("classpath:".length());
                if (resPath.startsWith("/")) {
                    resPath = resPath.substring(1);
                }
                if (resPath.toLowerCase(Locale.ROOT).endsWith(".svg")) {
                    FlatSVGIcon svg = new FlatSVGIcon(resPath, width, height, ProductImageStorage.class.getClassLoader());
                    if (svg.hasFound()) {
                        return svg;
                    }
                } else {
                    try (InputStream in = ProductImageStorage.class.getClassLoader().getResourceAsStream(resPath)) {
                        if (in != null) {
                            BufferedImage img = ImageIO.read(in);
                            if (img != null) {
                                return new ImageIcon(renderFramedThumbnail(img, width, height));
                            }
                        }
                    }
                }
            } else {
                Path file = Path.of(path);
                if (Files.isRegularFile(file)) {
                    BufferedImage img = ImageIO.read(file.toFile());
                    if (img != null) {
                        return new ImageIcon(renderFramedThumbnail(img, width, height));
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through cleanly to placeholder SVG
        }
        String fallbackRes = PLACEHOLDER_PATH.substring("classpath:/".length());
        return new FlatSVGIcon(fallbackRes, width, height, ProductImageStorage.class.getClassLoader());
    }

    private static BufferedImage renderFramedThumbnail(BufferedImage src, int width, int height) {
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            int arc = Math.min(14, Math.max(8, width / 5));
            RoundRectangle2D clip = new RoundRectangle2D.Double(0, 0, width - 1, height - 1, arc, arc);
            g2.setColor(Color.WHITE);
            g2.fill(clip);

            g2.setClip(clip);
            double pad = Math.max(2, width * 0.04);
            double availW = width - 2 * pad;
            double availH = height - 2 * pad;
            double scale = Math.min(availW / src.getWidth(), availH / src.getHeight());
            int drawW = Math.max(1, (int) Math.round(src.getWidth() * scale));
            int drawH = Math.max(1, (int) Math.round(src.getHeight() * scale));
            int x = (width - drawW) / 2;
            int y = (height - drawH) / 2;
            g2.drawImage(src, x, y, drawW, drawH, null);

            g2.setClip(null);
            g2.setColor(ThemeManager.BORDER_LIGHT);
            g2.draw(clip);
        } finally {
            g2.dispose();
        }
        return canvas;
    }

    private static String extractExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
