package com.loopy.shoestore.service;

import com.loopy.shoestore.common.DuplicateResourceException;
import com.loopy.shoestore.common.NotFoundException;
import com.loopy.shoestore.common.PageResult;
import com.loopy.shoestore.common.ValidationUtils;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.db.TransactionManager;
import com.loopy.shoestore.domain.AppModule;
import com.loopy.shoestore.domain.PermissionAction;
import com.loopy.shoestore.domain.Supplier;
import com.loopy.shoestore.repository.SupplierRepository;

import java.util.List;
import java.util.Map;

public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final TransactionManager txManager;
    private final SessionContext sessionContext;
    private final AuditService auditService;

    public SupplierService(
            SupplierRepository supplierRepository,
            TransactionManager txManager,
            SessionContext sessionContext,
            AuditService auditService
    ) {
        this.supplierRepository = supplierRepository;
        this.txManager = txManager;
        this.sessionContext = sessionContext;
        this.auditService = auditService;
    }

    public List<Supplier> listActiveSuppliers() {
        sessionContext.requireAuthenticated();
        return supplierRepository.findAllActive();
    }

    public PageResult<Supplier> searchSuppliers(String keyword, boolean activeOnly, int page, int size) {
        sessionContext.requireAuthenticated();
        return supplierRepository.search(keyword, activeOnly, page, size);
    }

    public Supplier createSupplier(String code, String name, String phone, String address) {
        sessionContext.requirePermission(AppModule.SUPPLIER, PermissionAction.CREATE);
        String cleanName = ValidationUtils.requireNonBlank(name, "Tên nhà cung cấp");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanAddress = (address == null || address.isBlank()) ? null : address.trim();

        String finalCode = (code == null || code.isBlank()) ? supplierRepository.nextSupplierCode() : code.trim().toUpperCase();
        supplierRepository.findByCode(finalCode).ifPresent(s -> {
            throw new DuplicateResourceException("Mã nhà cung cấp '" + finalCode + "' đã tồn tại.");
        });
        supplierRepository.findByPhone(cleanPhone).ifPresent(s -> {
            throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã thuộc về nhà cung cấp khác.");
        });

        return txManager.executeInTransaction(() -> {
            long id = supplierRepository.create(finalCode, cleanName, cleanPhone, cleanAddress);
            auditService.record("SUPPLIER_CREATED", "SUPPLIER", finalCode, null,
                    Map.of("code", finalCode, "name", cleanName, "phone", cleanPhone));
            return supplierRepository.findById(id).orElseThrow();
        });
    }

    public Supplier updateSupplier(long id, String name, String phone, String address, boolean active) {
        sessionContext.requirePermission(AppModule.SUPPLIER, PermissionAction.UPDATE);
        Supplier existing = supplierRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhà cung cấp ID=" + id));

        String cleanName = ValidationUtils.requireNonBlank(name, "Tên nhà cung cấp");
        String cleanPhone = ValidationUtils.requirePhone(phone);
        String cleanAddress = (address == null || address.isBlank()) ? null : address.trim();

        supplierRepository.findByPhone(cleanPhone)
                .filter(other -> other.id() != id)
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Số điện thoại '" + cleanPhone + "' đã thuộc về nhà cung cấp khác.");
                });

        return txManager.executeInTransaction(() -> {
            supplierRepository.update(id, cleanName, cleanPhone, cleanAddress, active);
            auditService.record(
                    "SUPPLIER_UPDATED", "SUPPLIER", existing.code(),
                    Map.of("name", existing.name(), "phone", existing.phone(), "active", existing.active()),
                    Map.of("name", cleanName, "phone", cleanPhone, "active", active)
            );
            return supplierRepository.findById(id).orElseThrow();
        });
    }

    /**
     * Hard-deletes an unused supplier, or soft-deactivates if referenced by purchase orders.
     */
    public boolean deleteSupplier(long id) {
        sessionContext.requirePermission(AppModule.SUPPLIER, PermissionAction.DELETE);
        Supplier existing = supplierRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy nhà cung cấp ID=" + id));

        return txManager.executeInTransaction(() -> {
            if (supplierRepository.isReferenced(id)) {
                supplierRepository.setActive(id, false);
                auditService.record("SUPPLIER_DEACTIVATED", "SUPPLIER", existing.code(),
                        Map.of("active", existing.active()), Map.of("active", false));
                return false;
            }
            supplierRepository.deleteById(id);
            auditService.record("SUPPLIER_DELETED", "SUPPLIER", existing.code(),
                    Map.of("code", existing.code(), "name", existing.name()), null);
            return true;
        });
    }
}
