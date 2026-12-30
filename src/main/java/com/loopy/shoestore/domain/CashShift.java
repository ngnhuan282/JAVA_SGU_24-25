package com.loopy.shoestore.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CashShift(
        long id,
        String shiftCode,
        long employeeId,
        String employeeCode,
        String employeeName,
        BigDecimal openingCash,
        BigDecimal expectedCash,
        BigDecimal actualCash,
        BigDecimal variance,
        ShiftStatus status,
        LocalDateTime openedAt,
        LocalDateTime closedAt,
        String note
) {
}
