package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.BulkVariantGenerationResult;
import com.loopy.shoestore.domain.Product;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.repository.BrandRepository;
import com.loopy.shoestore.repository.CategoryRepository;
import com.loopy.shoestore.repository.ProductRepository;
import com.loopy.shoestore.repository.ProductVariantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    @Mock
    private BrandRepository brandRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductVariantRepository variantRepository;
    @Mock
    private TransactionManager txManager;
    @Mock
    private AuditService auditService;

    private SessionContext sessionContext;
    private CatalogService catalogService;

    @BeforeEach
    void setUp() {
        sessionContext = new SessionContext();
        lenient().when(txManager.executeInTransaction(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        catalogService = new CatalogService(
                brandRepository, categoryRepository, productRepository, variantRepository,
                txManager, sessionContext, auditService, new AppEventBus()
        );
    }

    @Test
    void salesStaff_cannotCreateBrandOrProduct() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));

        assertThrows(AuthorizationException.class, () -> catalogService.createBrand("Puma"));
        assertThrows(AuthorizationException.class, () ->
                catalogService.createProduct("SP099", "Puma RS-X", 1L, 1L, null, null, null, null));
    }

    @Test
    void generateVariantsBulk_createsMissingCombinationsAndSkipsExisting() {
        sessionContext.setCurrentUser(new AuthenticatedUser(3L, 3L, "NV003", "warehouse", "Lê Cường", Role.WAREHOUSE_STAFF));

        LocalDateTime now = LocalDateTime.now();
        Product product = new Product(1L, "SP001", "Nike Air Max 90", 1L, "Nike", 1L, "Thể thao",
                "Vải", "Thể thao", null, null, true, now, now);
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));

        // Simulate Đen-41 already exists
        when(variantRepository.existsByProductColorSize(1L, "Đen", 41)).thenReturn(true);
        when(variantRepository.existsByProductColorSize(1L, "Đen", 42)).thenReturn(false);
        when(variantRepository.existsByProductColorSize(1L, "Trắng", 41)).thenReturn(false);
        when(variantRepository.existsByProductColorSize(1L, "Trắng", 42)).thenReturn(false);

        when(variantRepository.findBySku(anyString())).thenReturn(Optional.empty());
        when(variantRepository.findByBarcode(anyString())).thenReturn(Optional.empty());

        AtomicLong idGen = new AtomicLong(100);
        when(variantRepository.create(eq(1L), anyString(), anyString(), anyString(), anyInt(), any(), any(), eq(0), eq(5)))
                .thenAnswer(inv -> idGen.incrementAndGet());
        when(variantRepository.findById(anyLong())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            return Optional.of(new ProductVariant(
                    id, 1L, "SP001", "Nike Air Max 90", "Nike", "Thể thao",
                    "SKU-" + id, "8930000000" + id, "Đen", 42,
                    new BigDecimal("1500000"), new BigDecimal("2500000"), 0, 5, 0L, true, now, now
            ));
        });

        BulkVariantGenerationResult result = catalogService.generateVariantsBulk(
                1L,
                List.of("Đen", "Trắng"),
                List.of(41, 42),
                new BigDecimal("1500000"),
                new BigDecimal("2500000"),
                5
        );

        assertEquals(3, result.createdCount());
        assertEquals(1, result.skippedDuplicates());
        verify(auditService).record(eq("VARIANTS_BULK_GENERATED"), eq("PRODUCT"), eq("SP001"), any(), any());
    }

    @Test
    void updateVariantDetails_logsPriceChangeAudit() {
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));

        LocalDateTime now = LocalDateTime.now();
        ProductVariant oldVar = new ProductVariant(
                1L, 1L, "SP001", "Nike Air Max 90", "Nike", "Thể thao",
                "NIKE-AM90-BLK-42", "8930001000028", "Đen", 42,
                new BigDecimal("1650000"), new BigDecimal("2500000"), 14, 5, 0L, true, now, now
        );
        ProductVariant newVar = new ProductVariant(
                1L, 1L, "SP001", "Nike Air Max 90", "Nike", "Thể thao",
                "NIKE-AM90-BLK-42", "8930001000028", "Đen", 42,
                new BigDecimal("1650000"), new BigDecimal("2650000"), 14, 5, 1L, true, now, now
        );
        when(variantRepository.findById(1L)).thenReturn(Optional.of(oldVar), Optional.of(newVar));

        ProductVariant updated = catalogService.updateVariantDetails(
                1L, new BigDecimal("1650000"), new BigDecimal("2650000"), 5, true
        );

        assertEquals(new BigDecimal("2650000"), updated.sellingPrice());
        verify(auditService).record(eq("VARIANT_PRICE_UPDATED"), eq("PRODUCT_VARIANT"), eq("NIKE-AM90-BLK-42"), any(), any());
    }

    @Test
    void createVariant_rejectsInvalidSizeAndNonPositivePrice() {
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));
        LocalDateTime now = LocalDateTime.now();
        when(productRepository.findById(1L)).thenReturn(Optional.of(
                new Product(1L, "SP001", "Nike", 1L, "Nike", 1L, "Sneaker", null, null, null, null, true, now, now)
        ));

        assertThrows(ValidationException.class, () -> catalogService.createVariant(
                1L, null, null, "Đen", 15, BigDecimal.TEN, BigDecimal.valueOf(100000), 0, 5
        ));
        assertThrows(ValidationException.class, () -> catalogService.createVariant(
                1L, null, null, "Đen", 42, BigDecimal.TEN, BigDecimal.ZERO, 0, 5
        ));
    }
}
