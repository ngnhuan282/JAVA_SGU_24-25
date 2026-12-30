package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.domain.ShiftStatus;
import com.loopy.shoestore.domain.ShiftSummary;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.CashShiftRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Manages cashier cash-drawer shifts (Open Shift, Live Reconciliation, Close Shift).
 */
public class ShiftService {

    private final CashShiftRepository shiftRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;
    private final Clock clock;

    public ShiftService(
            CashShiftRepository shiftRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this(shiftRepository, txManager, sessionContext, auditService, eventBus, Clock.systemDefaultZone());
    }

    public ShiftService(
            CashShiftRepository shiftRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus,
            Clock clock
    ) {
        this.shiftRepository = shiftRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
        this.clock = clock;
    }

    public Optional<CashShift> getCurrentOpenShift() {
        AuthenticatedUser user = sessionContext.requireAuthenticated();
        return shiftRepository.findOpenByEmployeeId(user.employeeId());
    }

    public CashShift openShift(BigDecimal openingCash, String note) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.SHIFT, PermissionAction.CREATE);
        BigDecimal cleanOpening = ValidationUtils.requireNonNegativeAmount(openingCash, "Tiền mặt đầu ca")
                .setScale(2, RoundingMode.HALF_UP);
        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();

        CashShift opened = txManager.executeInTransaction(() -> {
            shiftRepository.findOpenByEmployeeId(actor.employeeId()).ifPresent(existing -> {
                throw new BusinessException(
                        "Bạn đang có ca mở (" + existing.shiftCode() + "). Vui lòng chốt ca hiện tại trước khi mở ca mới."
                );
            });

            LocalDateTime now = LocalDateTime.now(clock);
            String shiftCode = shiftRepository.nextShiftCode(now.toLocalDate());
            long id = shiftRepository.create(shiftCode, actor.employeeId(), cleanOpening, now, cleanNote);

            auditService.record("SHIFT_OPENED", "CASH_SHIFT", shiftCode, null,
                    Map.of("shiftCode", shiftCode, "employeeCode", actor.employeeCode(), "openingCash", cleanOpening));
            return shiftRepository.findById(id).orElseThrow();
        });

        eventBus.publish(new AppEvents.ShiftChangedEvent(opened.shiftCode()));
        return opened;
    }

    public ShiftSummary getShiftSummary(long shiftId) {
        sessionContext.requirePermission(AppModule.SHIFT, PermissionAction.VIEW);
        CashShift shift = shiftRepository.findById(shiftId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy ca làm việc ID=" + shiftId));
        return buildSummary(shift);
    }

    public ShiftSummary closeShift(long shiftId, BigDecimal actualCash, String note) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.SHIFT, PermissionAction.UPDATE);
        BigDecimal cleanActual = ValidationUtils.requireNonNegativeAmount(actualCash, "Tiền mặt thực đếm cuối ca")
                .setScale(2, RoundingMode.HALF_UP);
        String cleanNote = (note == null || note.isBlank()) ? null : note.trim();

        ShiftSummary summary = txManager.executeInTransaction(() -> {
            CashShift shift = shiftRepository.findByIdForUpdate(shiftId)
                    .orElseThrow(() -> new NotFoundException("Không tìm thấy ca làm việc ID=" + shiftId));

            if (shift.status() != ShiftStatus.OPEN) {
                throw new BusinessException("Ca làm việc '" + shift.shiftCode() + "' đã được chốt trước đó.");
            }
            boolean canCloseAnyShift = actor.role() == Role.ADMIN
                    || sessionContext.hasPermission(AppModule.SHIFT, PermissionAction.DELETE);
            if (!canCloseAnyShift && shift.employeeId() != actor.employeeId()) {
                throw new AuthorizationException("Bạn chỉ được phép chốt ca làm việc của chính mình.");
            }

            CashShiftRepository.ShiftOrderAggregates agg = shiftRepository.summarizeOrdersForShift(shiftId);
            BigDecimal expectedCash = shift.openingCash().add(agg.cashSales()).setScale(2, RoundingMode.HALF_UP);
            BigDecimal variance = cleanActual.subtract(expectedCash).setScale(2, RoundingMode.HALF_UP);
            LocalDateTime closedAt = LocalDateTime.now(clock);

            int updated = shiftRepository.closeShift(shiftId, expectedCash, cleanActual, variance, closedAt, cleanNote);
            if (updated != 1) {
                throw new BusinessException("Không thể chốt ca '" + shift.shiftCode() + "' do trạng thái đã thay đổi.");
            }

            auditService.record(
                    "SHIFT_CLOSED",
                    "CASH_SHIFT",
                    shift.shiftCode(),
                    Map.of("status", "OPEN", "openingCash", shift.openingCash()),
                    Map.of(
                            "status", "CLOSED",
                            "expectedCash", expectedCash,
                            "actualCash", cleanActual,
                            "variance", variance,
                            "completedOrders", agg.completedOrders(),
                            "cancelledOrders", agg.cancelledOrders()
                    )
            );

            CashShift closedShift = shiftRepository.findById(shiftId).orElseThrow();
            return toSummary(closedShift, agg, expectedCash);
        });

        eventBus.publish(new AppEvents.ShiftChangedEvent(summary.shift().shiftCode()));
        return summary;
    }

    public PageResult<CashShift> searchShifts(Long employeeId, ShiftStatus status,
                                              LocalDateTime from, LocalDateTime to, int page, int size) {
        AuthenticatedUser actor = sessionContext.requirePermission(AppModule.SHIFT, PermissionAction.VIEW);
        boolean canViewAll = actor.role() == Role.ADMIN
                || sessionContext.hasPermission(AppModule.SHIFT, PermissionAction.DELETE)
                || sessionContext.hasPermission(AppModule.AUDIT, PermissionAction.VIEW);
        Long effectiveEmployeeId = canViewAll ? employeeId : Long.valueOf(actor.employeeId());
        return shiftRepository.search(effectiveEmployeeId, status, from, to, page, size);
    }

    private ShiftSummary buildSummary(CashShift shift) {
        CashShiftRepository.ShiftOrderAggregates agg = shiftRepository.summarizeOrdersForShift(shift.id());
        BigDecimal expectedCash = shift.expectedCash() != null
                ? shift.expectedCash()
                : shift.openingCash().add(agg.cashSales()).setScale(2, RoundingMode.HALF_UP);
        return toSummary(shift, agg, expectedCash);
    }

    private static ShiftSummary toSummary(CashShift shift, CashShiftRepository.ShiftOrderAggregates agg, BigDecimal expectedCash) {
        BigDecimal totalRevenue = agg.cashSales().add(agg.bankTransferSales()).add(agg.cardSales())
                .setScale(2, RoundingMode.HALF_UP);
        return new ShiftSummary(
                shift,
                agg.completedOrders(),
                agg.cancelledOrders(),
                agg.cashSales(),
                agg.bankTransferSales(),
                agg.cardSales(),
                totalRevenue,
                expectedCash
        );
    }
}
