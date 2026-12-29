package com.loopy.shoestore.service;

import com.loopy.shoestore.common.AuthorizationException;
import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AuthenticatedUser;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.CustomerTier;
import com.loopy.shoestore.domain.Role;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private TransactionManager txManager;
    @Mock
    private AuditService auditService;

    private SessionContext sessionContext;
    private CustomerService customerService;

    @BeforeEach
    void setUp() {
        sessionContext = new SessionContext();
        lenient().when(txManager.executeInTransaction(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        customerService = new CustomerService(
                customerRepository, txManager, sessionContext, auditService, new AppEventBus()
        );
    }

    @Test
    void createCustomer_acceptsVietnameseFullNameWithSpacesAndDiacritics() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));

        LocalDateTime now = LocalDateTime.now();
        when(customerRepository.nextCustomerCode()).thenReturn("KH005");
        when(customerRepository.findByCode("KH005")).thenReturn(Optional.empty());
        when(customerRepository.findByPhone("0912345678")).thenReturn(Optional.empty());
        when(customerRepository.create("KH005", "Nguyễn Văn An", "0912345678", "Q.5, TP.HCM")).thenReturn(5L);
        when(customerRepository.findById(5L)).thenReturn(Optional.of(
                new Customer(5L, "KH005", "Nguyễn Văn An", "0912345678", "Q.5, TP.HCM", 0, CustomerTier.STANDARD, true, now, now)
        ));

        Customer created = customerService.createCustomer(null, "  Nguyễn   Văn An  ", "0912345678", "Q.5, TP.HCM");
        assertEquals("KH005", created.code());
        assertEquals("Nguyễn Văn An", created.fullName());
    }

    @Test
    void createCustomer_rejectsDigitsInNameAndInvalidPhone() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));

        assertThrows(ValidationException.class, () ->
                customerService.createCustomer(null, "Nguyễn Văn 123", "0912345678", "TP.HCM"));
        assertThrows(ValidationException.class, () ->
                customerService.createCustomer(null, "Nguyễn Văn An", "12345", "TP.HCM"));
    }

    @Test
    void createCustomer_rejectsDuplicatePhone() {
        sessionContext.setCurrentUser(new AuthenticatedUser(2L, 2L, "NV002", "sales", "Trần Bình", Role.SALES_STAFF));
        LocalDateTime now = LocalDateTime.now();
        when(customerRepository.nextCustomerCode()).thenReturn("KH005");
        when(customerRepository.findByCode("KH005")).thenReturn(Optional.empty());
        when(customerRepository.findByPhone("0945698712")).thenReturn(Optional.of(
                new Customer(1L, "KH001", "Nguyễn Lan", "0945698712", "Q.5", 0, CustomerTier.STANDARD, true, now, now)
        ));

        assertThrows(DuplicateResourceException.class, () ->
                customerService.createCustomer(null, "Trần Minh", "0945698712", "Q.1"));
    }

    @Test
    void warehouseStaff_cannotCreateCustomer() {
        sessionContext.setCurrentUser(new AuthenticatedUser(3L, 3L, "NV003", "warehouse", "Lê Cường", Role.WAREHOUSE_STAFF));

        assertThrows(AuthorizationException.class, () ->
                customerService.createCustomer(null, "Lê Hòa", "0912345678", "TP.HCM"));
    }
}
