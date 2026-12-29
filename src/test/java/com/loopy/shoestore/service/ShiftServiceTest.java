package com.loopy.shoestore.service;

import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.CashShift;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.repository.CashShiftRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ShiftServiceTest {

    @Mock
    private CashShiftRepository shiftRepository;
    @Mock
    private TransactionManager txManager;
    @Mock
    private AuditService auditService;

    private SessionContext sessionContext;
    private ShiftService shiftService;

    @BeforeEach
    void setUp() {
        sessionContext = new SessionContext();
        shiftService = new ShiftService(shiftRepository, txManager, sessionContext, auditService, new AppEventBus());
    }

    @Test
    void searchShifts_asAdminWithNullEmployeeId_doesNotThrowNullPointerException() {
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));
        PageResult<CashShift> emptyPage = new PageResult<>(List.of(), 0, 0, 50);
        when(shiftRepository.search(null, null, null, null, 0, 50)).thenReturn(emptyPage);

        PageResult<CashShift> result = shiftService.searchShifts(null, null, null, null, 0, 50);

        assertEquals(0, result.totalElements());
        verify(shiftRepository).search(null, null, null, null, 0, 50);
    }

    @Test
    void searchShifts_asSalesStaff_filtersByOwnEmployeeId() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));
        PageResult<CashShift> emptyPage = new PageResult<>(List.of(), 0, 0, 50);
        when(shiftRepository.search(2L, null, null, null, 0, 50)).thenReturn(emptyPage);

        shiftService.searchShifts(null, null, null, null, 0, 50);

        verify(shiftRepository).search(2L, null, null, null, 0, 50);
    }
}
