package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.MovementType;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.domain.PurchaseLineInput;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderItem;
import com.loopy.shoestore.domain.PurchaseOrderStatus;
import com.loopy.shoestore.domain.StockMovement;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.ProductVariantRepository;
import com.loopy.shoestore.repository.PurchaseOrderRepository;
import com.loopy.shoestore.repository.StockMovementRepository;
import com.loopy.shoestore.repository.SupplierRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages warehouse procurement workflow (DRAFT -> COMPLETED / CANCELLED),
 * weighted-average cost price recalculation, and stock movement ledger queries.
 */
public class PurchaseOrderService {

    private final PurchaseOrderRepository poRepository;
    private final SupplierRepository supplierRepository;
    private final ProductVariantRepository variantRepository;
    private final StockMovementRepository stockMovementRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;
    private final Clock clock;

    public PurchaseOrderService(
            PurchaseOrderRepository poRepository,
            SupplierRepository supplierRepository,
            ProductVariantRepository variantRepository,
            StockMovementRepository stockMovementRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this(poRepository, supplierRepository, variantRepository, stockMovementRepository,
                txManager, sessionContext, auditService, eventBus, Clock.systemDefaultZone());
    }

    public PurchaseOrderService(
            PurchaseOrderRepository poRepository,
            SupplierRepository supplierRepository,
            ProductVariantRepository variantRepository,
            StockMovementRepository stockMovementRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus,
            Clock clock
    ) {
        this.poRepository = poRepository;
        this.supplierRepository = supplierRepository;
        this.variantRepository = variantRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
        this.clock = clock;
    }

    public PurchaseOrder createDraft(long supplierId, List<PurchaseLineInput> items, String note) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.PURCHASE, PermissionAction.CREATE);
        Map<Long, PurchaseLineInput> consolidated = validateAndConsolidateLines(items);
        supplierRepository.findById(supplierId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhà cung cấp ID=" + supplierId));

        BigDecimal totalAmount = computeTotalAmount(consolidated);
        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();

        return txManager.executeInTransaction(() -> {
            for (Long variantId : consolidated.keySet()) {
                variantRepository.findById(variantId)
                        .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + variantId));
            }
            LocalDateTime now = LocalDateTime.now(clock);
            String poCode = poRepository.nextPoCode(now.toLocalDate());
            long poId = poRepository.createDraft(poCode, supplierId, actor.employeeId(), totalAmount, cleanNote);

            for (PurchaseLineInput line : consolidated.values()) {
                BigDecimal lineTotal = line.importPrice().multiply(BigDecimal.valueOf(line.quantity()))
                        .setScale(2, RoundingMode.HALF_UP);
                poRepository.insertItem(poId, line.variantId(), line.quantity(),
                        line.importPrice().setScale(2, RoundingMode.HALF_UP), lineTotal);
            }

            auditService.record("PURCHASE_DRAFT_CREATED", "PURCHASE_ORDER", poCode, null,
                    Map.of("poCode", poCode, "supplierId", supplierId, "totalAmount", totalAmount));
            return poRepository.findById(poId).orElseThrow();
        });
    }

    public PurchaseOrder updateDraft(long poId, long supplierId, List<PurchaseLineInput> items, String note) {
        sessionContext.requirePermission(AppModule.PURCHASE, PermissionAction.UPDATE);
        Map<Long, PurchaseLineInput> consolidated = validateAndConsolidateLines(items);
        supplierRepository.findById(supplierId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhà cung cấp ID=" + supplierId));

        BigDecimal totalAmount = computeTotalAmount(consolidated);
        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();

        return txManager.executeInTransaction(() -> {
            PurchaseOrder existing = poRepository.findByIdForUpdate(poId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy phiếu nhập ID=" + poId));
            if (existing.status() != PurchaseOrderStatus.DRAFT) {
                throw new BusinessException("Chỉ được chỉnh sửa phiếu nhập đang ở trạng thái DRAFT.");
            }
            for (Long variantId : consolidated.keySet()) {
                variantRepository.findById(variantId)
                        .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + variantId));
            }

            poRepository.updateDraftHeader(poId, supplierId, totalAmount, cleanNote);
            poRepository.deleteAllItems(poId);
            for (PurchaseLineInput line : consolidated.values()) {
                BigDecimal lineTotal = line.importPrice().multiply(BigDecimal.valueOf(line.quantity()))
                        .setScale(2, RoundingMode.HALF_UP);
                poRepository.insertItem(poId, line.variantId(), line.quantity(),
                        line.importPrice().setScale(2, RoundingMode.HALF_UP), lineTotal);
            }

            return poRepository.findById(poId).orElseThrow();
        });
    }

    public PurchaseOrder cancelDraft(long poId, String reason) {
        sessionContext.requirePermission(AppModule.PURCHASE, PermissionAction.DELETE);
        String cleanReason = ValidationUtils.requireNonBlank(reason, "Lý do hủy phiếu nhập");

        return txManager.executeInTransaction(() -> {
            PurchaseOrder existing = poRepository.findByIdForUpdate(poId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy phiếu nhập ID=" + poId));
            if (existing.status() != PurchaseOrderStatus.DRAFT) {
                throw new BusinessException("Chỉ được hủy phiếu nhập đang ở trạng thái DRAFT.");
            }

            String updatedNote = (existing.note() == null || existing.note().isBlank())
                    ? "[HỦY] " + cleanReason
                    : existing.note() + " | [HỦY] " + cleanReason;
            poRepository.markCancelled(poId, updatedNote);
            auditService.record("PURCHASE_CANCELLED", "PURCHASE_ORDER", existing.poCode(),
                    Map.of("status", "DRAFT"), Map.of("status", "CANCELLED", "reason", cleanReason));
            return poRepository.findById(poId).orElseThrow();
        });
    }

    /**
     * Completes a DRAFT purchase order inside a single ACID transaction:
     * increments inventory, recalculates weighted-average cost price, and records IMPORT stock movements.
     */
    public PurchaseOrder completePurchaseOrder(long poId) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.PURCHASE, PermissionAction.UPDATE);

        PurchaseOrder completed = txManager.executeInTransaction(() -> {
            PurchaseOrder po = poRepository.findByIdForUpdate(poId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy phiếu nhập ID=" + poId));
            if (po.status() != PurchaseOrderStatus.DRAFT) {
                throw new BusinessException("Phiếu nhập '" + po.poCode() + "' không ở trạng thái DRAFT nên không thể xác nhận.");
            }
            if (po.items().isEmpty()) {
                throw new ValidationException("Phiếu nhập phải có ít nhất 1 sản phẩm trước khi hoàn tất.");
            }

            List<Long> sortedVariantIds = po.items().stream()
                    .map(PurchaseOrderItem::variantId)
                    .distinct()
                    .sorted(Comparator.naturalOrder())
                    .toList();
            Map<Long, ProductVariant> lockedVariants = new HashMap<>();
            for (Long vid : sortedVariantIds) {
                lockedVariants.put(vid, variantRepository.findByIdForUpdate(vid)
                        .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + vid)));
            }

            for (PurchaseOrderItem item : po.items()) {
                ProductVariant v = lockedVariants.get(item.variantId());
                BigDecimal newCostPrice = calculateWeightedAverageCost(
                        v.stockQuantity(), v.costPrice(), item.quantity(), item.importPrice()
                );
                int balanceAfter = v.stockQuantity() + item.quantity();

                variantRepository.incrementStockAndCostPrice(v.id(), item.quantity(), newCostPrice);
                stockMovementRepository.create(
                        v.id(),
                        item.quantity(),
                        balanceAfter,
                        MovementType.IMPORT,
                        po.poCode(),
                        "Nhập kho theo phiếu " + po.poCode() + " (giá nhập " + item.importPrice() + "đ)",
                        actor.employeeId()
                );
            }

            LocalDateTime now = LocalDateTime.now(clock);
            int updated = poRepository.markCompleted(poId, now);
            if (updated != 1) {
                throw new BusinessException("Không thể hoàn tất phiếu nhập '" + po.poCode() + "'.");
            }

            auditService.record(
                    "PURCHASE_COMPLETED",
                    "PURCHASE_ORDER",
                    po.poCode(),
                    Map.of("status", "DRAFT"),
                    Map.of("status", "COMPLETED", "totalAmount", po.totalAmount(), "itemCount", po.items().size())
            );
            return poRepository.findById(poId).orElseThrow();
        });

        eventBus.publish(new AppEvents.InventoryChangedEvent("PURCHASE_COMPLETED:" + completed.poCode()));
        eventBus.publish(new AppEvents.CatalogChangedEvent("PURCHASE_COMPLETED:" + completed.poCode()));
        return completed;
    }

    public PurchaseOrder getPurchaseOrder(long id) {
        sessionContext.requireAuthenticated();
        return poRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy phiếu nhập ID=" + id));
    }

    public PageResult<PurchaseOrder> searchPurchaseOrders(String keyword, Long supplierId, PurchaseOrderStatus status,
                                                          LocalDateTime from, LocalDateTime to, int page, int size) {
        sessionContext.requireAuthenticated();
        return poRepository.search(keyword, supplierId, status, from, to, page, size);
    }

    public PageResult<StockMovement> searchStockMovements(Long variantId, MovementType type,
                                                          LocalDateTime from, LocalDateTime to, int page, int size) {
        sessionContext.requireAuthenticated();
        return stockMovementRepository.search(variantId, type, from, to, page, size);
    }

    public static BigDecimal calculateWeightedAverageCost(int oldStock, BigDecimal oldCost,
                                                          int addedQty, BigDecimal importPrice) {
        if (oldStock <= 0) {
            return importPrice.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal oldTotalValue = oldCost.multiply(BigDecimal.valueOf(oldStock));
        BigDecimal addedValue = importPrice.multiply(BigDecimal.valueOf(addedQty));
        BigDecimal totalQty = BigDecimal.valueOf((long) oldStock + addedQty);
        return oldTotalValue.add(addedValue).divide(totalQty, 2, RoundingMode.HALF_UP);
    }

    private static Map<Long, PurchaseLineInput> validateAndConsolidateLines(List<PurchaseLineInput> items) {
        if (items == null || items.isEmpty()) {
            throw new ValidationException("Phiếu nhập phải có ít nhất 1 sản phẩm.");
        }
        Map<Long, PurchaseLineInput> result = new LinkedHashMap<>();
        for (PurchaseLineInput item : items) {
            if (item == null || item.quantity() <= 0) {
                throw new ValidationException("Số lượng nhập phải lớn hơn 0.");
            }
            ValidationUtils.requirePositiveAmount(item.importPrice(), "Đơn giá nhập");
            if (result.containsKey(item.variantId())) {
                throw new ValidationException("Không được chọn trùng cùng một biến thể giày trong phiếu nhập (ID=" + item.variantId() + ").");
            }
            result.put(item.variantId(), item);
        }
        return result;
    }

    private static BigDecimal computeTotalAmount(Map<Long, PurchaseLineInput> lines) {
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseLineInput line : lines.values()) {
            total = total.add(line.importPrice().multiply(BigDecimal.valueOf(line.quantity())));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }
}
