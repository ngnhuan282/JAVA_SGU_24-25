package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.DiscountType;
import com.loopy.shoestore.domain.Promotion;
import com.loopy.shoestore.domain.PromotionScope;
import com.loopy.shoestore.repository.PromotionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PromotionServiceTest {

    @Mock
    private PromotionRepository promotionRepository;
    @Mock
    private TransactionManager txManager;
    @Mock
    private AuditService auditService;

    private PromotionService promotionService;

    @BeforeEach
    void setUp() {
        promotionService = new PromotionService(promotionRepository, txManager, new SessionContext(), auditService);
    }

    @Test
    void percentPromotion_respectsMaxDiscountCap() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        Promotion promo = new Promotion(
                1L, "VIP20", "Giảm 20% tối đa 500K", PromotionScope.ORDER, DiscountType.PERCENT,
                new BigDecimal("20.00"), new BigDecimal("1000000.00"), new BigDecimal("500000.00"),
                50, 10, now.minusDays(1), now.plusDays(10), true, List.of(), now, now
        );
        when(promotionRepository.findByCode("VIP20")).thenReturn(Optional.of(promo));

        PromotionService.VoucherDiscount vd = promotionService.validateOrderVoucher("vip20", new BigDecimal("5000000.00"), now);
        assertEquals(new BigDecimal("500000.00"), vd.discountAmount());
    }

    @Test
    void fixedVoucher_rejectsBelowMinOrderAndExpiredAndExhausted() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);

        Promotion minOrderPromo = new Promotion(
                2L, "LOOPY50K", "Giảm 50K", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                new BigDecimal("50000.00"), new BigDecimal("1000000.00"), null,
                100, 1, now.minusDays(1), now.plusDays(10), true, List.of(), now, now
        );
        when(promotionRepository.findByCode("LOOPY50K")).thenReturn(Optional.of(minOrderPromo));
        assertThrows(BusinessException.class, () ->
                promotionService.validateOrderVoucher("LOOPY50K", new BigDecimal("900000.00"), now));

        Promotion expiredPromo = new Promotion(
                3L, "OLD", "Hết hạn", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                new BigDecimal("50000.00"), BigDecimal.ZERO, null,
                10, 0, now.minusDays(10), now.minusDays(1), true, List.of(), now, now
        );
        when(promotionRepository.findByCode("OLD")).thenReturn(Optional.of(expiredPromo));
        assertThrows(BusinessException.class, () ->
                promotionService.validateOrderVoucher("OLD", new BigDecimal("1500000.00"), now));

        Promotion exhaustedPromo = new Promotion(
                4L, "FULL", "Hết lượt", PromotionScope.ORDER, DiscountType.FIXED_AMOUNT,
                new BigDecimal("50000.00"), BigDecimal.ZERO, null,
                5, 5, now.minusDays(1), now.plusDays(5), true, List.of(), now, now
        );
        when(promotionRepository.findByCode("FULL")).thenReturn(Optional.of(exhaustedPromo));
        assertThrows(BusinessException.class, () ->
                promotionService.validateOrderVoucher("FULL", new BigDecimal("1500000.00"), now));
    }

    @Test
    void findBestProductDiscount_selectsHighestAvailableDiscount() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 29, 10, 0);
        Promotion p10 = new Promotion(
                1L, "P10", "10%", PromotionScope.PRODUCT, DiscountType.PERCENT,
                new BigDecimal("10.00"), BigDecimal.ZERO, null, null, 0,
                now.minusDays(1), now.plusDays(1), true, List.of(1L), now, now
        );
        Promotion pFixed = new Promotion(
                2L, "P300K", "300K", PromotionScope.PRODUCT, DiscountType.FIXED_AMOUNT,
                new BigDecimal("300000.00"), BigDecimal.ZERO, null, null, 0,
                now.minusDays(1), now.plusDays(1), true, List.of(1L), now, now
        );
        when(promotionRepository.findActiveProductPromotions(1L, now)).thenReturn(List.of(p10, pFixed));

        // On 2,500,000: 10% = 250,000 vs 300,000 -> picks 300,000
        assertEquals(new BigDecimal("300000.00"),
                promotionService.findBestProductDiscountPerUnit(1L, new BigDecimal("2500000.00"), now));
    }

    @Test
    void weightedAverageCostCalculation_isExact() {
        // 0 stock -> uses import price directly
        assertEquals(new BigDecimal("1750000.00"),
                PurchaseOrderService.calculateWeightedAverageCost(0, BigDecimal.ZERO, 10, new BigDecimal("1750000")));

        // (10 * 1,800,000 + 10 * 2,000,000) / 20 = 1,900,000.00
        assertEquals(new BigDecimal("1900000.00"),
                PurchaseOrderService.calculateWeightedAverageCost(10, new BigDecimal("1800000.00"), 10, new BigDecimal("2000000.00")));
    }
}
