package com.loopy.shoestore.service;

import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.Brand;
import com.loopy.shoestore.domain.BulkVariantGenerationResult;
import com.loopy.shoestore.domain.Category;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.VariantFilter;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.BrandRepository;
import com.loopy.shoestore.repository.CategoryRepository;
import com.loopy.shoestore.repository.ProductRepository;
import com.loopy.shoestore.repository.ProductVariantRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Manages shoe catalog: Brands, Categories, Product models, and Color x Size SKU Variants.
 */
public class CatalogService {

    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;

    public CatalogService(
            BrandRepository brandRepository,
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            ProductVariantRepository variantRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.variantRepository = variantRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
    }

    // --- Brands ---

    public List<Brand> listBrands(boolean activeOnly) {
        sessionContext.requireAuthenticated();
        return brandRepository.findAll(activeOnly);
    }

    public Brand createBrand(String name) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên thương hiệu");
        brandRepository.findByNameIgnoreCase(cleanName).ifPresent(b -> {
            throw new DuplicateResourceException("Thương hiệu '" + cleanName + "' đã tồn tại.");
        });

        Brand created = txManager.executeInTransaction(() -> {
            long id = brandRepository.create(cleanName);
            auditService.record("BRAND_CREATED", "BRAND", String.valueOf(id), null, Map.of("name", cleanName));
            return brandRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("BRAND_CREATED"));
        return created;
    }

    public Brand updateBrand(long id, String name, boolean active) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.UPDATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên thương hiệu");
        Brand existing = brandRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy thương hiệu ID=" + id));

        brandRepository.findByNameIgnoreCase(cleanName)
                .filter(other -> other.id() != id)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Thương hiệu '" + cleanName + "' đã tồn tại.");
                });

        Brand updated = txManager.executeInTransaction(() -> {
            brandRepository.update(id, cleanName, active);
            auditService.record(
                    "BRAND_UPDATED", "BRAND", String.valueOf(id),
                    Map.of("name", existing.name(), "active", existing.active()),
                    Map.of("name", cleanName, "active", active)
            );
            return brandRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("BRAND_UPDATED"));
        return updated;
    }

    // --- Categories ---

    public List<Category> listCategories(boolean activeOnly) {
        sessionContext.requireAuthenticated();
        return categoryRepository.findAll(activeOnly);
    }

    public Category createCategory(String name) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên loại giày");
        categoryRepository.findByNameIgnoreCase(cleanName).ifPresent(c -> {
            throw new DuplicateResourceException("Loại giày '" + cleanName + "' đã tồn tại.");
        });

        Category created = txManager.executeInTransaction(() -> {
            long id = categoryRepository.create(cleanName);
            auditService.record("CATEGORY_CREATED", "CATEGORY", String.valueOf(id), null, Map.of("name", cleanName));
            return categoryRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("CATEGORY_CREATED"));
        return created;
    }

    public Category updateCategory(long id, String name, boolean active) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.UPDATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên loại giày");
        Category existing = categoryRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy loại giày ID=" + id));

        categoryRepository.findByNameIgnoreCase(cleanName)
                .filter(other -> other.id() != id)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Loại giày '" + cleanName + "' đã tồn tại.");
                });

        Category updated = txManager.executeInTransaction(() -> {
            categoryRepository.update(id, cleanName, active);
            auditService.record(
                    "CATEGORY_UPDATED", "CATEGORY", String.valueOf(id),
                    Map.of("name", existing.name(), "active", existing.active()),
                    Map.of("name", cleanName, "active", active)
            );
            return categoryRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("CATEGORY_UPDATED"));
        return updated;
    }

    // --- Products ---

    public PageResult<Product> searchProducts(String keyword, Long brandId, Long categoryId,
                                              boolean activeOnly, int page, int size) {
        sessionContext.requireAuthenticated();
        return productRepository.search(keyword, brandId, categoryId, activeOnly, page, size);
    }

    public Product getProduct(long id) {
        sessionContext.requireAuthenticated();
        return productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sản phẩm ID=" + id));
    }

    public Product createProduct(String code, String name, long brandId, long categoryId,
                                 String material, String style, String description, String imagePath) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên sản phẩm");

        brandRepository.findById(brandId)
                .orElseThrow(() -> new NotFoundException("Thương hiệu không tồn tại (ID=" + brandId + ")."));
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Loại giày không tồn tại (ID=" + categoryId + ")."));

        String finalCode = (code == null || code.isBlank()) ? productRepository.nextProductCode() : code.trim().toUpperCase();
        productRepository.findByCode(finalCode).ifPresent(p -> {
            throw new DuplicateResourceException("Mã sản phẩm '" + finalCode + "' đã tồn tại.");
        });

        Product created = txManager.executeInTransaction(() -> {
            long id = productRepository.create(
                    finalCode, cleanName, brandId, categoryId,
                    trimOrNull(material), trimOrNull(style), trimOrNull(description), trimOrNull(imagePath)
            );
            auditService.record("PRODUCT_CREATED", "PRODUCT", finalCode, null,
                    Map.of("code", finalCode, "name", cleanName, "brandId", brandId, "categoryId", categoryId));
            return productRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("PRODUCT_CREATED:" + finalCode));
        return created;
    }

    public Product updateProduct(long id, String name, long brandId, long categoryId,
                                 String material, String style, String description, String imagePath, boolean active) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.UPDATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên sản phẩm");
        Product existing = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sản phẩm ID=" + id));

        brandRepository.findById(brandId)
                .orElseThrow(() -> new NotFoundException("Thương hiệu không tồn tại (ID=" + brandId + ")."));
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Loại giày không tồn tại (ID=" + categoryId + ")."));

        Product updated = txManager.executeInTransaction(() -> {
            productRepository.update(
                    id, cleanName, brandId, categoryId,
                    trimOrNull(material), trimOrNull(style), trimOrNull(description), trimOrNull(imagePath), active
            );
            auditService.record(
                    "PRODUCT_UPDATED", "PRODUCT", existing.code(),
                    Map.of("name", existing.name(), "active", existing.active()),
                    Map.of("name", cleanName, "active", active)
            );
            return productRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("PRODUCT_UPDATED:" + existing.code()));
        return updated;
    }

    /**
     * Updates only the product's image path (supports local uploaded files or clearing to null) with Audit Logging.
     */
    public Product updateProductImage(long productId, String imagePath) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.UPDATE);
        Product existing = productRepository.findById(productId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sản phẩm ID=" + productId));
        String cleanPath = trimOrNull(imagePath);

        Product updated = txManager.executeInTransaction(() -> {
            productRepository.update(
                    productId, existing.name(), existing.brandId(), existing.categoryId(),
                    existing.material(), existing.style(), existing.description(), cleanPath, existing.active()
            );
            auditService.record(
                    "PRODUCT_IMAGE_UPDATED", "PRODUCT", existing.code(),
                    Map.of("imagePath", existing.imagePath() != null ? existing.imagePath() : ""),
                    Map.of("imagePath", cleanPath != null ? cleanPath : "")
            );
            return productRepository.findById(productId).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("PRODUCT_IMAGE_UPDATED:" + existing.code()));
        return updated;
    }

    // --- Product Variants (SKUs) ---

    public PageResult<ProductVariant> searchVariants(VariantFilter filter, int page, int size) {
        sessionContext.requireAuthenticated();
        return variantRepository.search(filter, page, size);
    }

    public List<ProductVariant> listVariantsByProduct(long productId, boolean activeOnly) {
        sessionContext.requireAuthenticated();
        return variantRepository.findByProductId(productId, activeOnly);
    }

    public List<ProductVariant> listLowStockVariants() {
        sessionContext.requireAuthenticated();
        return variantRepository.findLowStock();
    }

    public ProductVariant findVariantBySkuOrBarcode(String code) {
        sessionContext.requireAuthenticated();
        String trimmed = ValidationUtils.requireNonBlank(code, "SKU / Mã vạch");
        return variantRepository.findBySkuOrBarcode(trimmed)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày với mã '" + trimmed + "'."));
    }

    public ProductVariant createVariant(long productId, String sku, String barcode, String color, int size,
                                        BigDecimal costPrice, BigDecimal sellingPrice, int initialStock, int minStockThreshold) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.CREATE);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sản phẩm ID=" + productId));

        String cleanColor = ValidationUtils.requireNonBlank(color, "Màu sắc");
        ValidationUtils.requireShoeSize(size);
        ValidationUtils.requireNonNegativeAmount(costPrice, "Giá vốn");
        ValidationUtils.requirePositiveAmount(sellingPrice, "Giá bán");
        if (initialStock < 0) {
            throw new ValidationException("Số lượng tồn kho ban đầu phải >= 0.");
        }
        if (minStockThreshold < 0) {
            throw new ValidationException("Ngưỡng cảnh báo tồn kho phải >= 0.");
        }
        if (variantRepository.existsByProductColorSize(productId, cleanColor, size)) {
            throw new DuplicateResourceException(
                    "Biến thể màu '" + cleanColor + "' - size " + size + " của sản phẩm '" + product.name() + "' đã tồn tại."
            );
        }

        String finalSku = (sku == null || sku.isBlank())
                ? generateUniqueSku(product, cleanColor, size)
                : sku.trim().toUpperCase();
        variantRepository.findBySku(finalSku).ifPresent(v -> {
            throw new DuplicateResourceException("Mã SKU '" + finalSku + "' đã tồn tại.");
        });

        String finalBarcode = (barcode == null || barcode.isBlank())
                ? generateUniqueBarcode(productId, cleanColor, size)
                : barcode.trim();
        variantRepository.findByBarcode(finalBarcode).ifPresent(v -> {
            throw new DuplicateResourceException("Mã vạch '" + finalBarcode + "' đã tồn tại.");
        });

        ProductVariant created = txManager.executeInTransaction(() -> {
            long id = variantRepository.create(
                    productId, finalSku, finalBarcode, cleanColor, size,
                    costPrice, sellingPrice, initialStock, minStockThreshold
            );
            auditService.record("VARIANT_CREATED", "PRODUCT_VARIANT", finalSku, null,
                    Map.of("sku", finalSku, "color", cleanColor, "size", size, "sellingPrice", sellingPrice));
            return variantRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CatalogChangedEvent("VARIANT_CREATED:" + finalSku));
        eventBus.publish(new AppEvents.InventoryChangedEvent("VARIANT_CREATED:" + finalSku));
        return created;
    }

    /**
     * Generates Color x Size variants in a single ACID transaction, skipping combinations that already exist.
     */
    public BulkVariantGenerationResult generateVariantsBulk(
            long productId,
            List<String> colors,
            List<Integer> sizes,
            BigDecimal costPrice,
            BigDecimal sellingPrice,
            int minStockThreshold
    ) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.CREATE);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy sản phẩm ID=" + productId));

        if (colors == null || colors.isEmpty()) {
            throw new ValidationException("Vui lòng chọn ít nhất một màu sắc.");
        }
        if (sizes == null || sizes.isEmpty()) {
            throw new ValidationException("Vui lòng chọn ít nhất một kích thước.");
        }
        ValidationUtils.requireNonNegativeAmount(costPrice, "Giá vốn");
        ValidationUtils.requirePositiveAmount(sellingPrice, "Giá bán");
        if (minStockThreshold < 0) {
            throw new ValidationException("Ngưỡng cảnh báo tồn kho phải >= 0.");
        }

        Set<String> normalizedColors = new LinkedHashSet<>();
        for (String c : colors) {
            normalizedColors.add(ValidationUtils.requireNonBlank(c, "Màu sắc"));
        }
        Set<Integer> normalizedSizes = new LinkedHashSet<>();
        for (Integer s : sizes) {
            if (s == null) {
                throw new ValidationException("Kích thước không hợp lệ.");
            }
            normalizedSizes.add(ValidationUtils.requireShoeSize(s));
        }

        BulkVariantGenerationResult result = txManager.executeInTransaction(() -> {
            List<ProductVariant> created = new ArrayList<>();
            int skipped = 0;

            for (String color : normalizedColors) {
                for (int size : normalizedSizes) {
                    if (variantRepository.existsByProductColorSize(productId, color, size)) {
                        skipped++;
                        continue;
                    }
                    String sku = generateUniqueSku(product, color, size);
                    String barcode = generateUniqueBarcode(productId, color, size);
                    long id = variantRepository.create(
                            productId, sku, barcode, color, size,
                            costPrice, sellingPrice, 0, minStockThreshold
                    );
                    created.add(variantRepository.findById(id).orElseThrow());
                }
            }

            if (!created.isEmpty()) {
                auditService.record(
                        "VARIANTS_BULK_GENERATED",
                        "PRODUCT",
                        product.code(),
                        null,
                        Map.of("productCode", product.code(), "createdCount", created.size(), "skippedDuplicates", skipped)
                );
            }
            return new BulkVariantGenerationResult(created, skipped);
        });

        if (result.createdCount() > 0) {
            eventBus.publish(new AppEvents.CatalogChangedEvent("VARIANTS_BULK_GENERATED:" + product.code()));
            eventBus.publish(new AppEvents.InventoryChangedEvent("VARIANTS_BULK_GENERATED:" + product.code()));
        }
        return result;
    }

    public ProductVariant updateVariantDetails(long variantId, BigDecimal costPrice, BigDecimal sellingPrice,
                                               int minStockThreshold, boolean active) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.UPDATE);
        ValidationUtils.requireNonNegativeAmount(costPrice, "Giá vốn");
        ValidationUtils.requirePositiveAmount(sellingPrice, "Giá bán");
        if (minStockThreshold < 0) {
            throw new ValidationException("Ngưỡng cảnh báo tồn kho phải >= 0.");
        }

        ProductVariant existing = variantRepository.findById(variantId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + variantId));

        ProductVariant updated = txManager.executeInTransaction(() -> {
            variantRepository.updateDetails(variantId, costPrice, sellingPrice, minStockThreshold, active);
            boolean priceChanged = existing.sellingPrice().compareTo(sellingPrice) != 0
                    || existing.costPrice().compareTo(costPrice) != 0;
            String action = priceChanged ? "VARIANT_PRICE_UPDATED" : "VARIANT_UPDATED";
            auditService.record(
                    action,
                    "PRODUCT_VARIANT",
                    existing.sku(),
                    Map.of("costPrice", existing.costPrice(), "sellingPrice", existing.sellingPrice(), "active", existing.active()),
                    Map.of("costPrice", costPrice, "sellingPrice", sellingPrice, "active", active)
            );
            return variantRepository.findById(variantId).orElseThrow();
        });

        eventBus.publish(new AppEvents.CatalogChangedEvent("VARIANT_UPDATED:" + existing.sku()));
        return updated;
    }

    /**
     * Permanently deletes an unreferenced SKU variant, or safely deactivates it if referenced by orders/stock ledger.
     * @return {@code true} if hard-deleted, {@code false} if soft-deactivated.
     */
    public boolean deleteVariant(long variantId) {
        sessionContext.requirePermission(AppModule.CATALOG, PermissionAction.DELETE);
        ProductVariant existing = variantRepository.findById(variantId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + variantId));

        boolean hardDeleted = txManager.executeInTransaction(() -> {
            if (variantRepository.isReferenced(variantId)) {
                variantRepository.setActive(variantId, false);
                auditService.record("VARIANT_DEACTIVATED", "PRODUCT_VARIANT", existing.sku(),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            variantRepository.deleteById(variantId);
            auditService.record("VARIANT_DELETED", "PRODUCT_VARIANT", existing.sku(),
                    Map.of("sku", existing.sku(), "color", existing.color(), "size", existing.size()), null);
            return true;
        });

        eventBus.publish(new AppEvents.CatalogChangedEvent("VARIANT_DELETED:" + existing.sku()));
        eventBus.publish(new AppEvents.InventoryChangedEvent("VARIANT_DELETED:" + existing.sku()));
        return hardDeleted;
    }

    private String generateUniqueSku(Product product, String color, int size) {
        String brandToken = ValidationUtils.toAsciiToken(product.brandName(), 4);
        String codeToken = ValidationUtils.toAsciiToken(product.code(), 6);
        String colorToken = ValidationUtils.toAsciiToken(color, 4);
        String base = brandToken + "-" + codeToken + "-" + colorToken + "-" + size;

        String candidate = base;
        int suffix = 1;
        while (variantRepository.findBySku(candidate).isPresent()) {
            candidate = base + "-" + suffix++;
        }
        return candidate;
    }

    private String generateUniqueBarcode(long productId, String color, int size) {
        int colorHash = Math.abs(color.toLowerCase().hashCode()) % 1000;
        long baseNum = 893_000_000_000L
                + (productId % 10_000L) * 100_000L
                + colorHash * 100L
                + (size % 100);
        String candidate = String.format("%013d", baseNum);
        int offset = 1;
        while (variantRepository.findByBarcode(candidate).isPresent()) {
            candidate = String.format("%013d", baseNum + offset++);
        }
        return candidate;
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
