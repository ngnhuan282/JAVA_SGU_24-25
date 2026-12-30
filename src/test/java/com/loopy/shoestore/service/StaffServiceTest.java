package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.Account;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Employee;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.repository.AccountRepository;
import com.loopy.shoestore.repository.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private TransactionManager txManager;
    @Mock
    private AuditService auditService;

    private SessionContext sessionContext;
    private StaffService staffService;

    @BeforeEach
    void setUp() {
        sessionContext = new SessionContext();
        lenient().when(txManager.executeInTransaction(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        staffService = new StaffService(
                employeeRepository, accountRepository, txManager, sessionContext, auditService, new AppEventBus()
        );
    }

    @Test
    void nonAdmin_isDeniedStaffManagement() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));

        assertThrows(AuthorizationException.class, () -> staffService.searchEmployees(null, true));
        assertThrows(AuthorizationException.class, () -> staffService.listAccounts());
    }

    @Test
    void updateEmployee_logsSalaryChangeAudit() {
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));
        LocalDateTime now = LocalDateTime.now();
        Employee oldEmp = new Employee(2L, "NV002", "Trần Bình", "0903333444", "binh@loopy.vn",
                new BigDecimal("13000000"), true, now, now);
        Employee updatedEmp = new Employee(2L, "NV002", "Trần Bình", "0903333444", "binh@loopy.vn",
                new BigDecimal("15000000"), true, now, now);

        when(employeeRepository.findById(2L)).thenReturn(Optional.of(oldEmp), Optional.of(updatedEmp));
        when(employeeRepository.findByPhone("0903333444")).thenReturn(Optional.of(oldEmp));
        when(employeeRepository.findByEmailIgnoreCase("binh@loopy.vn")).thenReturn(Optional.of(oldEmp));

        Employee result = staffService.updateEmployee(2L, "Trần Bình", "0903333444", "binh@loopy.vn",
                new BigDecimal("15000000"), true);

        assertEquals(new BigDecimal("15000000"), result.baseSalary());
        verify(auditService).record(eq("EMPLOYEE_SALARY_UPDATED"), eq("EMPLOYEE"), eq("NV002"), any(), any());
    }

    @Test
    void admin_cannotDeactivateOwnSignedInAccount() {
        sessionContext.setCurrentUser(new AuthenticatedUser(1L, 1L, "NV001", "admin", "Nguyễn An", Role.ADMIN));
        LocalDateTime now = LocalDateTime.now();
        Account ownAccount = new Account(1L, 1L, "NV001", "Nguyễn An", true, "admin", "hash", Role.ADMIN,
                0, null, true, now, now, now);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(ownAccount));

        assertThrows(BusinessException.class, () -> staffService.updateAccountRoleAndStatus(1L, Role.ADMIN, false));
        assertThrows(BusinessException.class, () -> staffService.updateAccountRoleAndStatus(1L, Role.SALES_STAFF, true));
    }
}
