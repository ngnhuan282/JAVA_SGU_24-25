package com.loopy.shoestore.service;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.InsufficientStockException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.CreateOrderRequest;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.CustomerTier;
import com.loopy.shoestore.domain.MovementType;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.OrderItem;
import com.loopy.shoestore.domain.OrderLineInput;
import com.loopy.shoestore.domain.OrderStatus;
import com.loopy.shoestore.domain.PaymentMethod;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.ProductVariant;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.CashShiftRepository;
import com.loopy.shoestore.repository.CustomerRepository;
import com.loopy.shoestore.repository.OrderRepository;
import com.loopy.shoestore.repository.ProductVariantRepository;
import com.loopy.shoestore.repository.PromotionRepository;
import com.loopy.shoestore.repository.StockMovementRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Core transactional POS order service:
 * - ACID order creation with deadlock-free row-level stock locking & voucher consumption
 * - Admin order cancellation with full stock, voucher, and loyalty reversal
 * - Shoe size exchange (same model, same price) with atomic dual stock movements
 */
public class OrderService {

    private static final BigDecimal LOYALTY_POINTS_STEP = new BigDecimal("100000");

    private final OrderRepository orderRepository;
    private final ProductVariantRepository variantRepository;
    private final CustomerRepository customerRepository;
    private final CashShiftRepository shiftRepository;
    private final PromotionRepository promotionRepository;
    private final StockMovementRepository stockMovementRepository;
    private final PromotionService promotionService;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;
    private final Clock clock;

    public OrderService(
            OrderRepository orderRepository,
            ProductVariantRepository variantRepository,
            CustomerRepository customerRepository,
            CashShiftRepository shiftRepository,
            PromotionRepository promotionRepository,
            StockMovementRepository stockMovementRepository,
            PromotionService promotionService,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this(orderRepository, variantRepository, customerRepository, shiftRepository, promotionRepository,
                stockMovementRepository, promotionService, txManager, sessionContext, auditService, eventBus,
                Clock.systemDefaultZone());
    }

    public OrderService(
            OrderRepository orderRepository,
            ProductVariantRepository variantRepository,
            CustomerRepository customerRepository,
            CashShiftRepository shiftRepository,
            PromotionRepository promotionRepository,
            StockMovementRepository stockMovementRepository,
            PromotionService promotionService,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus,
            Clock clock
    ) {
        this.orderRepository = orderRepository;
        this.variantRepository = variantRepository;
        this.customerRepository = customerRepository;
        this.shiftRepository = shiftRepository;
        this.promotionRepository = promotionRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.promotionService = promotionService;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
        this.clock = clock;
    }

    private record PreparedOrderLine(
            ProductVariant variant,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal costPriceSnapshot,
            BigDecimal lineDiscount,
            BigDecimal lineTotal
    ) {
    }

    public Order createOrder(CreateOrderRequest request) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.POS, PermissionAction.CREATE);
        if (request == null || request.items() == null || request.items().isEmpty()) {
            throw new ValidationException("Giỏ hàng phải có ít nhất 1 sản phẩm.");
        }
        if (request.paymentMethod() == null) {
            throw new ValidationException("Vui lòng chọn phương thức thanh toán.");
        }

        // Consolidate duplicate variant lines cleanly
        Map<Long, Integer> qtyByVariant = new LinkedHashMap<>();
        for (OrderLineInput line : request.items()) {
            if (line == null || line.quantity() <= 0) {
                throw new ValidationException("Số lượng mỗi sản phẩm phải lớn hơn 0.");
            }
            qtyByVariant.merge(line.variantId(), line.quantity(), Integer::sum);
        }

        // Deterministic ascending lock order prevents AB/BA InnoDB deadlocks under concurrent POS traffic
        List<Long> sortedVariantIds = qtyByVariant.keySet().stream()
                .sorted(Comparator.naturalOrder())
                .toList();

        Order created = txManager.executeInTransaction(() -> {
            LocalDateTime now = LocalDateTime.now(clock);

            Long shiftId = shiftRepository.findOpenByEmployeeId(actor.employeeId())
                    .map(CashShift::id)
                    .orElse(null);

            Customer customer = null;
            if (request.customerId() != null) {
                customer = customerRepository.findById(request.customerId())
                        .orElseThrow(() -> new NotFoundException("Không tìm thấy khách hàng ID=" + request.customerId()));
                if (!customer.active()) {
                    throw new BusinessException("Khách hàng '" + customer.code() + "' đã bị vô hiệu hóa.");
                }
            }

            // 1. Lock every variant row in deterministic order & validate stock
            Map<Long, ProductVariant> lockedVariants = new HashMap<>();
            for (Long variantId : sortedVariantIds) {
                ProductVariant variant = variantRepository.findByIdForUpdate(variantId)
                        .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + variantId));
                if (!variant.active()) {
                    throw new BusinessException("Sản phẩm '" + variant.sku() + "' hiện đã ngừng kinh doanh.");
                }
                int requestedQty = qtyByVariant.get(variantId);
                if (variant.stockQuantity() < requestedQty) {
                    throw new InsufficientStockException(
                            "Không đủ tồn kho cho " + variant.sku() + " (" + variant.productName()
                                    + " - " + variant.color() + " size " + variant.size()
                                    + "): yêu cầu " + requestedQty + ", còn lại " + variant.stockQuantity() + "."
                    );
                }
                lockedVariants.put(variantId, variant);
            }

            // 2. Price items, apply product-level promotions & snapshot weighted-average cost price
            List<PreparedOrderLine> preparedLines = new ArrayList<>();
            BigDecimal subtotal = BigDecimal.ZERO;
            BigDecimal productDiscountTotal = BigDecimal.ZERO;

            for (Map.Entry<Long, Integer> entry : qtyByVariant.entrySet()) {
                ProductVariant v = lockedVariants.get(entry.getKey());
                int qty = entry.getValue();
                BigDecimal unitPrice = v.sellingPrice();
                BigDecimal discountPerUnit = promotionService.findBestProductDiscountPerUnit(v.productId(), unitPrice, now);
                BigDecimal lineGross = unitPrice.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
                BigDecimal lineDiscount = discountPerUnit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
                BigDecimal lineTotal = lineGross.subtract(lineDiscount).setScale(2, RoundingMode.HALF_UP);

                subtotal = subtotal.add(lineGross);
                productDiscountTotal = productDiscountTotal.add(lineDiscount);
                preparedLines.add(new PreparedOrderLine(v, qty, unitPrice, v.costPrice(), lineDiscount, lineTotal));
            }

            BigDecimal afterProductDiscount = subtotal.subtract(productDiscountTotal).setScale(2, RoundingMode.HALF_UP);

            // 3. Apply optional order-level voucher and consume 1 usage slot atomically
            Long promotionId = null;
            BigDecimal voucherDiscount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            if (request.voucherCode() != null && !request.voucherCode().isBlank()) {
                PromotionService.VoucherDiscount vd = promotionService.validateOrderVoucher(
                        request.voucherCode(), afterProductDiscount, now
                );
                int consumed = promotionRepository.incrementUsedCountAtomic(vd.promotion().id());
                if (consumed != 1) {
                    throw new BusinessException("Mã voucher '" + vd.promotion().code() + "' đã hết lượt sử dụng.");
                }
                promotionId = vd.promotion().id();
                voucherDiscount = vd.discountAmount();
            }

            BigDecimal totalDiscount = productDiscountTotal.add(voucherDiscount).setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalAmount = subtotal.subtract(totalDiscount).setScale(2, RoundingMode.HALF_UP);

            // 4. Validate payment details
            BigDecimal cashReceived = null;
            BigDecimal changeAmount = null;
            if (request.paymentMethod() == PaymentMethod.CASH) {
                if (request.cashReceived() == null || request.cashReceived().compareTo(totalAmount) < 0) {
                    throw new ValidationException("Tiền khách đưa phải lớn hơn hoặc bằng tổng thanh toán (" + totalAmount + "đ).");
                }
                cashReceived = request.cashReceived().setScale(2, RoundingMode.HALF_UP);
                changeAmount = cashReceived.subtract(totalAmount).setScale(2, RoundingMode.HALF_UP);
            }

            // 5. Persist order header & items
            String orderCode = orderRepository.nextOrderCode(now.toLocalDate());
            String cleanNote = (request.note() == null || request.note().isBlank()) ? null : request.note().trim();
            long orderId = orderRepository.createOrder(
                    orderCode,
                    shiftId,
                    customer != null ? customer.id() : null,
                    actor.employeeId(),
                    promotionId,
                    subtotal.setScale(2, RoundingMode.HALF_UP),
                    totalDiscount,
                    totalAmount,
                    request.paymentMethod(),
                    cashReceived,
                    changeAmount,
                    cleanNote,
                    now
            );

            // 6. Persist line items, decrement locked variants atomically & record stock movements
            for (PreparedOrderLine line : preparedLines) {
                ProductVariant v = line.variant();
                orderRepository.insertOrderItem(
                        orderId, v.id(), line.quantity(), line.unitPrice(),
                        line.costPriceSnapshot(), line.lineDiscount(), line.lineTotal()
                );

                int updated = variantRepository.decrementStockAtomic(v.id(), line.quantity(), v.version());
                if (updated != 1) {
                    throw new InsufficientStockException("Tồn kho biến thể " + v.sku() + " vừa thay đổi, vui lòng thử lại.");
                }
                int balanceAfter = v.stockQuantity() - line.quantity();
                stockMovementRepository.create(
                        v.id(),
                        -line.quantity(),
                        balanceAfter,
                        MovementType.SALE,
                        orderCode,
                        "Bán hàng hóa đơn " + orderCode,
                        actor.employeeId()
                );
            }

            // 7. Award loyalty points & recalculate customer tier
            if (customer != null) {
                int earnedPoints = computeLoyaltyPoints(totalAmount);
                if (earnedPoints > 0) {
                    int newPoints = customer.loyaltyPoints() + earnedPoints;
                    customerRepository.updateLoyalty(customer.id(), newPoints, CustomerTier.fromPoints(newPoints));
                }
            }

            auditService.record("ORDER_CREATED", "ORDER", orderCode, null, Map.of(
                    "orderCode", orderCode,
                    "totalAmount", totalAmount,
                    "paymentMethod", request.paymentMethod().name(),
                    "itemCount", preparedLines.size()
            ));

            return orderRepository.findById(orderId).orElseThrow();
        });

        eventBus.publish(new AppEvents.OrderChangedEvent(created.orderCode()));
        eventBus.publish(new AppEvents.InventoryChangedEvent("ORDER_CREATED:" + created.orderCode()));
        if (created.shiftId() != null) {
            eventBus.publish(new AppEvents.ShiftChangedEvent("ORDER_CREATED:" + created.orderCode()));
        }
        return created;
    }

    public Order cancelOrder(long orderId, String reason) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.ORDERS, PermissionAction.DELETE);
        String cleanReason = ValidationUtils.requireNonBlank(reason, "Lý do hủy hóa đơn");

        Order cancelled = txManager.executeInTransaction(() -> {
            Order order = orderRepository.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy hóa đơn ID=" + orderId));
            if (order.status() != OrderStatus.COMPLETED) {
                throw new BusinessException("Chỉ có thể hủy hóa đơn đang ở trạng thái COMPLETED.");
            }

            // Lock all variants in ascending order before restoring stock
            List<Long> sortedVariantIds = order.items().stream()
                    .map(OrderItem::variantId)
                    .distinct()
                    .sorted()
                    .toList();
            Map<Long, ProductVariant> lockedVariants = new HashMap<>();
            for (Long vid : sortedVariantIds) {
                lockedVariants.put(vid, variantRepository.findByIdForUpdate(vid).orElseThrow());
            }

            for (OrderItem item : order.items()) {
                ProductVariant v = lockedVariants.get(item.variantId());
                variantRepository.incrementStock(v.id(), item.quantity());
                int balanceAfter = v.stockQuantity() + item.quantity();
                stockMovementRepository.create(
                        v.id(),
                        item.quantity(),
                        balanceAfter,
                        MovementType.ORDER_CANCEL,
                        order.orderCode(),
                        "Hoàn kho hủy đơn " + order.orderCode() + ": " + cleanReason,
                        actor.employeeId()
                );
            }

            if (order.promotionId() != null) {
                promotionRepository.decrementUsedCount(order.promotionId());
            }

            if (order.customerId() != null) {
                customerRepository.findById(order.customerId()).ifPresent(customer -> {
                    int deducted = computeLoyaltyPoints(order.totalAmount());
                    int newPoints = Math.max(0, customer.loyaltyPoints() - deducted);
                    customerRepository.updateLoyalty(customer.id(), newPoints, CustomerTier.fromPoints(newPoints));
                });
            }

            String updatedNote = (order.note() == null || order.note().isBlank())
                    ? "[HỦY] " + cleanReason
                    : order.note() + " | [HỦY] " + cleanReason;
            orderRepository.updateOrderStatus(order.id(), OrderStatus.CANCELLED, updatedNote);

            auditService.record(
                    "ORDER_CANCELLED",
                    "ORDER",
                    order.orderCode(),
                    Map.of("status", "COMPLETED", "totalAmount", order.totalAmount()),
                    Map.of("status", "CANCELLED", "reason", cleanReason)
            );

            return orderRepository.findById(order.id()).orElseThrow();
        });

        eventBus.publish(new AppEvents.OrderChangedEvent(cancelled.orderCode()));
        eventBus.publish(new AppEvents.InventoryChangedEvent("ORDER_CANCELLED:" + cancelled.orderCode()));
        if (cancelled.shiftId() != null) {
            eventBus.publish(new AppEvents.ShiftChangedEvent("ORDER_CANCELLED:" + cancelled.orderCode()));
        }
        return cancelled;
    }

    /**
     * Exchanges shoe size on a completed order for another variant of the SAME shoe model and SAME selling price.
     * Atomically restores stock on old SKU, deducts stock on new SKU, updates order_items, and logs both stock movements.
     */
    public Order exchangeShoeSize(long orderId, long oldVariantId, long newVariantId, int quantity, String reason) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.ORDERS, PermissionAction.UPDATE);
        if (quantity <= 0) {
            throw new ValidationException("Số lượng đổi size phải lớn hơn 0.");
        }
        if (oldVariantId == newVariantId) {
            throw new ValidationException("Size mới phải khác size hiện tại.");
        }
        String cleanReason = ValidationUtils.requireNonBlank(reason, "Lý do đổi size");

        Order updated = txManager.executeInTransaction(() -> {
            Order order = orderRepository.findByIdForUpdate(orderId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy hóa đơn ID=" + orderId));
            if (order.status() != OrderStatus.COMPLETED) {
                throw new BusinessException("Chỉ được đổi size cho hóa đơn đã hoàn thành.");
            }

            OrderItem oldItem = order.items().stream()
                    .filter(i -> i.variantId() == oldVariantId)
                    .findFirst()
                    .orElseThrow(() -> new NotFoundException("Hóa đơn không chứa biến thể giày cần đổi."));
            if (quantity > oldItem.quantity()) {
                throw new ValidationException("Số lượng đổi (" + quantity + ") vượt quá số lượng đã mua (" + oldItem.quantity() + ").");
            }

            // Lock old & new variants in ascending ID order to avoid deadlocks
            long firstId = Math.min(oldVariantId, newVariantId);
            long secondId = Math.max(oldVariantId, newVariantId);
            ProductVariant first = variantRepository.findByIdForUpdate(firstId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + firstId));
            ProductVariant second = variantRepository.findByIdForUpdate(secondId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy biến thể giày ID=" + secondId));

            ProductVariant oldVariant = first.id() == oldVariantId ? first : second;
            ProductVariant newVariant = first.id() == newVariantId ? first : second;

            if (oldVariant.productId() != newVariant.productId()) {
                throw new BusinessException("Chỉ hỗ trợ đổi size trong cùng một mẫu giày.");
            }
            if (!newVariant.active()) {
                throw new BusinessException("Biến thể mới (" + newVariant.sku() + ") đã ngừng kinh doanh.");
            }
            if (oldVariant.sellingPrice().compareTo(newVariant.sellingPrice()) != 0) {
                throw new BusinessException("Biến thể mới có giá bán khác với biến thể cũ; không thể đổi ngang giá.");
            }
            if (newVariant.stockQuantity() < quantity) {
                throw new InsufficientStockException(
                        "Không đủ tồn kho size " + newVariant.size() + " (" + newVariant.sku()
                                + "): cần " + quantity + ", còn " + newVariant.stockQuantity() + "."
                );
            }

            // 1. Restore old size stock & deduct new size stock
            variantRepository.incrementStock(oldVariant.id(), quantity);
            stockMovementRepository.create(
                    oldVariant.id(),
                    quantity,
                    oldVariant.stockQuantity() + quantity,
                    MovementType.SIZE_EXCHANGE_IN,
                    order.orderCode(),
                    "Khách trả size " + oldVariant.size() + " đổi sang size " + newVariant.size() + " (" + cleanReason + ")",
                    actor.employeeId()
            );

            int dec = variantRepository.decrementStockAtomic(newVariant.id(), quantity, newVariant.version());
            if (dec != 1) {
                throw new InsufficientStockException("Tồn kho size mới vừa thay đổi, vui lòng thử lại.");
            }
            stockMovementRepository.create(
                    newVariant.id(),
                    -quantity,
                    newVariant.stockQuantity() - quantity,
                    MovementType.SIZE_EXCHANGE_OUT,
                    order.orderCode(),
                    "Xuất size " + newVariant.size() + " đổi từ size " + oldVariant.size() + " (" + cleanReason + ")",
                    actor.employeeId()
            );

            // 2. Update order_items cleanly while preserving UNIQUE(order_id, variant_id) & exact order totals
            OrderItem existingNewItem = order.items().stream()
                    .filter(i -> i.variantId() == newVariantId)
                    .findFirst()
                    .orElse(null);

            if (oldItem.quantity() == quantity && existingNewItem == null) {
                orderRepository.swapOrderItemVariant(oldItem.id(), newVariant.id(), newVariant.costPrice());
            } else {
                BigDecimal exchangedDiscount = oldItem.discountAmount()
                        .multiply(BigDecimal.valueOf(quantity))
                        .divide(BigDecimal.valueOf(oldItem.quantity()), 2, RoundingMode.HALF_UP);
                BigDecimal exchangedGross = oldItem.unitPrice()
                        .multiply(BigDecimal.valueOf(quantity))
                        .setScale(2, RoundingMode.HALF_UP);
                BigDecimal exchangedLineTotal = exchangedGross.subtract(exchangedDiscount).setScale(2, RoundingMode.HALF_UP);

                int remainingOldQty = oldItem.quantity() - quantity;
                if (remainingOldQty == 0) {
                    orderRepository.deleteOrderItem(oldItem.id());
                } else {
                    BigDecimal remainingDiscount = oldItem.discountAmount().subtract(exchangedDiscount).setScale(2, RoundingMode.HALF_UP);
                    BigDecimal remainingTotal = oldItem.lineTotal().subtract(exchangedLineTotal).setScale(2, RoundingMode.HALF_UP);
                    orderRepository.updateOrderItemAmounts(oldItem.id(), remainingOldQty, remainingDiscount, remainingTotal);
                }

                if (existingNewItem != null) {
                    orderRepository.updateOrderItemAmounts(
                            existingNewItem.id(),
                            existingNewItem.quantity() + quantity,
                            existingNewItem.discountAmount().add(exchangedDiscount).setScale(2, RoundingMode.HALF_UP),
                            existingNewItem.lineTotal().add(exchangedLineTotal).setScale(2, RoundingMode.HALF_UP)
                    );
                } else {
                    orderRepository.insertOrderItem(
                            order.id(), newVariant.id(), quantity, oldItem.unitPrice(),
                            newVariant.costPrice(), exchangedDiscount, exchangedLineTotal
                    );
                }
            }

            auditService.record(
                    "ORDER_SIZE_EXCHANGED",
                    "ORDER",
                    order.orderCode(),
                    Map.of("sku", oldVariant.sku(), "size", oldVariant.size(), "color", oldVariant.color()),
                    Map.of("sku", newVariant.sku(), "size", newVariant.size(), "color", newVariant.color(), "quantity", quantity, "reason", cleanReason)
            );

            return orderRepository.findById(order.id()).orElseThrow();
        });

        eventBus.publish(new AppEvents.OrderChangedEvent(updated.orderCode()));
        eventBus.publish(new AppEvents.InventoryChangedEvent("SIZE_EXCHANGE:" + updated.orderCode()));
        return updated;
    }

    public Order getOrder(long id) {
        sessionContext.requireAuthenticated();
        return orderRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy hóa đơn ID=" + id));
    }

    public PageResult<Order> searchOrders(String keyword, OrderStatus status, PaymentMethod paymentMethod,
                                          LocalDateTime from, LocalDateTime to, int page, int size) {
        sessionContext.requireAuthenticated();
        return orderRepository.search(keyword, status, paymentMethod, from, to, page, size);
    }

    public List<Order> listOrdersByCustomer(long customerId) {
        sessionContext.requireAuthenticated();
        return orderRepository.findByCustomerId(customerId);
    }

    private static int computeLoyaltyPoints(BigDecimal totalAmount) {
        if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        return totalAmount.divide(LOYALTY_POINTS_STEP, 0, RoundingMode.FLOOR).intValue();
    }
}
