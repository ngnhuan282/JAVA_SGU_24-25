package com.loopy.shoestore.service;

import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.config.SessionContext;
import com.loopy.shoestore.domain.DashboardKpi;
import com.loopy.shoestore.domain.RevenuePoint;
import com.loopy.shoestore.domain.TopSellingProduct;
import com.loopy.shoestore.repository.ReportRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class ReportService {

    private final ReportRepository reportRepository;
    private final SessionContext sessionContext;

    public ReportService(ReportRepository reportRepository, SessionContext sessionContext) {
        this.reportRepository = reportRepository;
        this.sessionContext = sessionContext;
    }

    public DashboardKpi getDashboardKpi() {
        sessionContext.requireAuthenticated();
        return reportRepository.getDashboardKpi(LocalDate.now());
    }

    public DashboardKpi getDashboardKpi(LocalDate referenceDate) {
        sessionContext.requireAuthenticated();
        return reportRepository.getDashboardKpi(referenceDate);
    }

    public List<RevenuePoint> getDailyRevenue(LocalDate from, LocalDate to) {
        sessionContext.requireAuthenticated();
        if (from == null || to == null) {
            throw new ValidationException("Vui lòng chọn đầy đủ từ ngày và đến ngày.");
        }
        if (from.isAfter(to)) {
            throw new ValidationException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
        }
        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new ValidationException("Khoảng thời gian lọc theo ngày không vượt quá 366 ngày.");
        }
        return reportRepository.getDailyRevenue(from, to);
    }

    public List<RevenuePoint> getMonthlyRevenue(int year) {
        sessionContext.requireAuthenticated();
        return reportRepository.getMonthlyRevenue(year);
    }

    public List<TopSellingProduct> getTopSellingProducts(LocalDate from, LocalDate to, int limit) {
        sessionContext.requireAuthenticated();
        if (from == null || to == null || from.isAfter(to)) {
            throw new ValidationException("Khoảng thời gian thống kê sản phẩm bán chạy không hợp lệ.");
        }
        return reportRepository.getTopSellingProducts(from, to, Math.max(1, Math.min(limit, 50)));
    }

    public List<Integer> getAvailableYears() {
        sessionContext.requireAuthenticated();
        return reportRepository.getAvailableYears();
    }
}
