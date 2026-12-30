package com.loopy.shoestore.service;

import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.Customer;
import com.loopy.shoestore.domain.CustomerTier;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.event.AppEventBus;
import com.loopy.shoestore.event.AppEvents;
import com.loopy.shoestore.repository.CustomerRepository;

import java.util.Map;

public class CustomerService {

    private final CustomerRepository customerRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;
    private final AppEventBus eventBus;

    public CustomerService(
            CustomerRepository customerRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService,
            AppEventBus eventBus
    ) {
        this.customerRepository = customerRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
        this.eventBus = eventBus;
    }

    public PageResult<Customer> searchCustomers(String keyword, CustomerTier tier, boolean activeOnly, int page, int size) {
        sessionContext.requireAuthenticated();
        return customerRepository.search(keyword, tier, activeOnly, page, size);
    }

    public Customer getCustomer(long id) {
        sessionContext.requireAuthenticated();
        return customerRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy khách hàng ID=" + id));
    }

    public Customer createCustomer(String code, String fullName, String phone, String address) {
        sessionContext.requirePermission(AppModule.CUSTOMER, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requirePersonName(fullName, "Họ tên khách hàng");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanAddress = (address == null || address.isBlank()) ? null : address.trim();

        String finalCode = (code == null || code.isBlank()) ? customerRepository.nextCustomerCode() : code.trim().toUpperCase();
        customerRepository.findByCode(finalCode).ifPresent(c -> {
            throw new DuplicateResourceException("Mã khách hàng '" + finalCode + "' đã tồn tại.");
        });
        customerRepository.findByPhone(cleanPhone).ifPresent(c -> {
            throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã thuộc về khách hàng khác.");
        });

        Customer created = txManager.executeInTransaction(() -> {
            long id = customerRepository.create(finalCode, cleanName, cleanPhone, cleanAddress);
            auditService.record("CUSTOMER_CREATED", "CUSTOMER", finalCode, null,
                    Map.of("code", finalCode, "fullName", cleanName, "phone", cleanPhone));
            return customerRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CustomerChangedEvent(finalCode));
        return created;
    }

    public Customer updateCustomer(long id, String fullName, String phone, String address, boolean active) {
        sessionContext.requirePermission(AppModule.CUSTOMER, PermissionAction.UPDATE);
        Customer existing = customerRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy khách hàng ID=" + id));

        String cleanName = ValidationUtils.requirePersonName(fullName, "Họ tên khách hàng");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanAddress = (address == null || address.isBlank()) ? null : address.trim();

        customerRepository.findByPhone(cleanPhone)
                .filter(other -> other.id() != id)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã thuộc về khách hàng khác.");
                });

        Customer updated = txManager.executeInTransaction(() -> {
            customerRepository.update(id, cleanName, cleanPhone, cleanAddress, active);
            auditService.record(
                    "CUSTOMER_UPDATED", "CUSTOMER", existing.code(),
                    Map.of("fullName", existing.fullName(), "phone", existing.phone(), "active", existing.active()),
                    Map.of("fullName", cleanName, "phone", cleanPhone, "active", active)
            );
            return customerRepository.findById(id).orElseThrow();
        });
        eventBus.publish(new AppEvents.CustomerChangedEvent(existing.code()));
        return updated;
    }

    /**
     * Hard-deletes a customer without orders, or soft-deactivates if referenced by historical orders.
     * @return {@code true} if permanently deleted, {@code false} if deactivated.
     */
    public boolean deleteCustomer(long id) {
        sessionContext.requirePermission(AppModule.CUSTOMER, PermissionAction.DELETE);
        Customer existing = customerRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy khách hàng ID=" + id));

        boolean hardDeleted = txManager.executeInTransaction(() -> {
            if (customerRepository.isReferenced(id)) {
                customerRepository.setActive(id, false);
                auditService.record("CUSTOMER_DEACTIVATED", "CUSTOMER", existing.code(),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            customerRepository.deleteById(id);
            auditService.record("CUSTOMER_DELETED", "CUSTOMER", existing.code(),
                    Map.of("code", existing.code(), "fullName", existing.fullName()), null);
            return true;
        });
        eventBus.publish(new AppEvents.CustomerChangedEvent(existing.code()));
        return hardDeleted;
    }
}
