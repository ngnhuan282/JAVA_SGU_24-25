package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.DiscountType;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Promotion;
import com.loopy.shoestore.domain.PromotionScope;
import com.loopy.shoestore.repository.PromotionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Manages product-level promotions and order-level discount vouchers.
 */
public class PromotionService {

    public record VoucherDiscount(Promotion promotion, BigDecimal discountAmount) {
    }

    private final PromotionRepository promotionRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;

    public PromotionService(
            PromotionRepository promotionRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService
    ) {
        this.promotionRepository = promotionRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
    }

    public List<Promotion> searchPromotions(String keyword, PromotionScope scope, boolean activeOnly) {
        sessionContext.requireAuthenticated();
        return promotionRepository.search(keyword, scope, activeOnly);
    }

    public List<Promotion> listActiveOrderVouchers(LocalDateTime now) {
        sessionContext.requireAuthenticated();
        return promotionRepository.findActiveOrderVouchers(now);
    }

    public Promotion createPromotion(
            String code,
            String name,
            PromotionScope scope,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal minOrderAmount,
            BigDecimal maxDiscountAmount,
            Integer usageLimit,
            LocalDateTime startDate,
            LocalDateTime endDate,
            List<Long> productIds
    ) {
        sessionContext.requirePermission(AppModule.PROMOTION, PermissionAction.CREATE);
        String cleanCode = ValidationUtils.requireNonBlank(code, "Mã khuyến mãi").toUpperCase();
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên khuyến mãi");
        validatePromotionFields(scope, discountType, discountValue, minOrderAmount, maxDiscountAmount, usageLimit, startDate, endDate, productIds);

        promotionRepository.findByCode(cleanCode).ifPresent(p -> {
            throw new DuplicateResourceException("Mã khuyến mãi '" + cleanCode + "' đã tồn tại.");
        });

        BigDecimal safeMinOrder = minOrderAmount == null ? BigDecimal.ZERO : minOrderAmount;
        return txManager.executeInTransaction(() -> {
            long id = promotionRepository.create(
                    cleanCode, cleanName, scope, discountType, discountValue,
                    safeMinOrder, maxDiscountAmount, usageLimit, startDate, endDate
            );
            if (scope == PromotionScope.PRODUCT) {
                promotionRepository.replaceProductTargets(id, productIds);
            }
            auditService.record("PROMOTION_CREATED", "PROMOTION", cleanCode, null,
                    Map.of("code", cleanCode, "scope", scope.name(), "discountType", discountType.name(), "discountValue", discountValue));
            return promotionRepository.findById(id).orElseThrow();
        });
    }

    public Promotion updatePromotion(
            long id,
            String name,
            PromotionScope scope,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal minOrderAmount,
            BigDecimal maxDiscountAmount,
            Integer usageLimit,
            LocalDateTime startDate,
            LocalDateTime endDate,
            boolean active,
            List<Long> productIds
    ) {
        sessionContext.requirePermission(AppModule.PROMOTION, PermissionAction.UPDATE);
        Promotion existing = promotionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy khuyến mãi ID=" + id));

        String cleanName = ValidationUtils.requireNonBlank(name, "Tên khuyến mãi");
        validatePromotionFields(scope, discountType, discountValue, minOrderAmount, maxDiscountAmount, usageLimit, startDate, endDate, productIds);

        BigDecimal safeMinOrder = minOrderAmount == null ? BigDecimal.ZERO : minOrderAmount;
        return txManager.executeInTransaction(() -> {
            promotionRepository.update(
                    id, cleanName, scope, discountType, discountValue,
                    safeMinOrder, maxDiscountAmount, usageLimit, startDate, endDate, active
            );
            if (scope == PromotionScope.PRODUCT) {
                promotionRepository.replaceProductTargets(id, productIds);
            } else {
                promotionRepository.replaceProductTargets(id, List.of());
            }
            auditService.record(
                    "PROMOTION_UPDATED", "PROMOTION", existing.code(),
                    Map.of("discountValue", existing.discountValue(), "active", existing.active()),
                    Map.of("discountValue", discountValue, "active", active)
            );
            return promotionRepository.findById(id).orElseThrow();
        });
    }

    /**
     * Hard-deletes an unused promotion, or soft-deactivates if already referenced by orders.
     */
    public boolean deletePromotion(long id) {
        sessionContext.requirePermission(AppModule.PROMOTION, PermissionAction.DELETE);
        Promotion existing = promotionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy khuyến mãi ID=" + id));

        return txManager.executeInTransaction(() -> {
            if (promotionRepository.isReferenced(id)) {
                promotionRepository.setActive(id, false);
                auditService.record("PROMOTION_DEACTIVATED", "PROMOTION", existing.code(),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            promotionRepository.deleteById(id);
            auditService.record("PROMOTION_DELETED", "PROMOTION", existing.code(),
                    Map.of("code", existing.code(), "name", existing.name()), null);
            return true;
        });
    }

    /**
     * Returns the best active product-level discount amount per single unit of a shoe model.
     */
    public BigDecimal findBestProductDiscountPerUnit(long productId, BigDecimal unitPrice, LocalDateTime now) {
        List<Promotion> promos = promotionRepository.findActiveProductPromotions(productId, now);
        return promos.stream()
                .map(p -> p.calculateDiscount(unitPrice))
                .max(Comparator.naturalOrder())
                .orElse(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * Validates an order-level voucher code against the current timestamp and order subtotal.
     */
    public VoucherDiscount validateOrderVoucher(String voucherCode, BigDecimal orderSubtotal, LocalDateTime now) {
        String cleanCode = ValidationUtils.requireNonBlank(voucherCode, "Mã voucher").toUpperCase();
        Promotion promo = promotionRepository.findByCode(cleanCode)
                .orElseThrow(() -> new NotFoundException("Mã voucher '" + cleanCode + "' không tồn tại."));

        if (promo.scope() != PromotionScope.ORDER) {
            throw new BusinessException("Mã '" + cleanCode + "' không phải là voucher giảm giá hóa đơn.");
        }
        if (!promo.active()) {
            throw new BusinessException("Mã voucher '" + cleanCode + "' đã ngừng áp dụng.");
        }
        if (now.isBefore(promo.startDate()) || now.isAfter(promo.endDate())) {
            throw new BusinessException("Mã voucher '" + cleanCode + "' chưa đến hoặc đã hết thời gian áp dụng.");
        }
        if (promo.usageLimit() != null && promo.usedCount() >= promo.usageLimit()) {
            throw new BusinessException("Mã voucher '" + cleanCode + "' đã hết lượt sử dụng.");
        }
        if (orderSubtotal.compareTo(promo.minOrderAmount()) < 0) {
            throw new BusinessException(
                    "Đơn hàng chưa đạt giá trị tối thiểu (" + promo.minOrderAmount().toPlainString()
                            + "đ) để áp dụng voucher '" + cleanCode + "'."
            );
        }

        BigDecimal discount = promo.calculateDiscount(orderSubtotal);
        return new VoucherDiscount(promo, discount);
    }

    private static void validatePromotionFields(
            PromotionScope scope,
            DiscountType discountType,
            BigDecimal discountValue,
            BigDecimal minOrderAmount,
            BigDecimal maxDiscountAmount,
            Integer usageLimit,
            LocalDateTime startDate,
            LocalDateTime endDate,
            List<Long> productIds
    ) {
        if (scope == null) {
            throw new ValidationException("Vui lòng chọn phạm vi khuyến mãi (Sản phẩm / Hóa đơn).");
        }
        if (discountType == null) {
            throw new ValidationException("Vui lòng chọn loại giảm giá (Phần trăm / Số tiền).");
        }
        ValidationUtils.requirePositiveAmount(discountValue, "Giá trị giảm giá");
        if (discountType == DiscountType.PERCENT && discountValue.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ValidationException("Phần trăm giảm giá không được vượt quá 100%.");
        }
        if (minOrderAmount != null && minOrderAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException("Giá trị đơn tối thiểu phải >= 0.");
        }
        if (maxDiscountAmount != null && maxDiscountAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException("Mức giảm tối đa phải > 0.");
        }
        if (usageLimit != null && usageLimit <= 0) {
            throw new ValidationException("Giới hạn lượt sử dụng phải > 0.");
        }
        if (startDate == null || endDate == null || !endDate.isAfter(startDate)) {
            throw new ValidationException("Ngày kết thúc phải sau ngày bắt đầu.");
        }
        if (scope == PromotionScope.PRODUCT && (productIds == null || productIds.isEmpty())) {
            throw new ValidationException("Khuyến mãi theo sản phẩm phải chọn ít nhất 1 mẫu giày áp dụng.");
        }
    }
}
