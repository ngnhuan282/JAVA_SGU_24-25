package com.loopy.shoestore.report;

import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.domain.Order;
import com.loopy.shoestore.domain.OrderItem;
import com.loopy.shoestore.domain.PaymentMethod;
import com.loopy.shoestore.domain.PurchaseOrder;
import com.loopy.shoestore.domain.PurchaseOrderItem;
import com.loopy.shoestore.domain.ShiftSummary;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;

import java.awt.Color;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Generates authentic monochrome (pure Black & White) print-ready Vietnamese UTF-8 PDF forms
 * modeled after real-world laser/thermal retail documents:
 * - Sales Invoice (Hóa đơn bán hàng) with optional B&W VietQR for bank transfers
 * - Warehouse Purchase Order Receipt (Phiếu nhập kho)
 * - Cashier Shift Handover & Cash Drawer Reconciliation Sheet (Phiếu bàn giao ca)
 */
public class PdfReportService {

    private static final String FONT_REGULAR = "/fonts/SVN-Times New Roman.ttf";
    private static final String FONT_BOLD = "/fonts/SVN-Times New Roman Bold.ttf";
    private static final String FONT_ITALIC = "/fonts/SVN-Times New Roman Italic.ttf";

    private static final String STORE_NAME = "CỬA HÀNG GIÀY LOOPY SHOE STORE";
    private static final String STORE_ADDRESS = "Địa chỉ: 273 An Dương Vương, Phường 3, Quận 5, TP. Hồ Chí Minh";
    private static final String STORE_CONTACT = "Hotline: 1900 2802   |   Website: loopyshoestore.vn";

    private static final Color INK_BLACK = Color.BLACK;
    private static final Color BORDER_BLACK = new Color(55, 55, 55);
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final VietQrGenerator vietQrGenerator;

    public PdfReportService(VietQrGenerator vietQrGenerator) {
        this.vietQrGenerator = vietQrGenerator;
    }

    public void exportOrderInvoice(Order order, Path outputFile) {
        try {
            ensureParentDir(outputFile);
            FontSet fonts = loadFonts();
            DecimalFormat vnd = BarcodeLabelService.createVndFormat();

            Document doc = new Document(PageSize.A4, 40, 40, 34, 34);
            try (var out = Files.newOutputStream(outputFile)) {
                PdfWriter.getInstance(doc, out);
                doc.open();

                addStoreHeader(doc, fonts, "HÓA ĐƠN BÁN HÀNG", "Số: " + order.orderCode(), order.createdAt());

                // Order metadata block (2 clean columns, borderless)
                PdfPTable meta = new PdfPTable(new float[]{52f, 48f});
                meta.setWidthPercentage(100);
                meta.setSpacingAfter(10);
                addMetaCell(meta, "Khách hàng: " + (order.customerName() != null
                        ? order.customerName() + " (" + order.customerCode() + ")" : "Khách lẻ"), fonts.normal105);
                addMetaCell(meta, "Ngày giờ lập: " + order.createdAt().format(DT_FMT), fonts.normal105);
                addMetaCell(meta, "Nhân viên thu ngân: " + order.employeeName() + " (" + order.employeeCode() + ")", fonts.normal105);
                addMetaCell(meta, "Hình thức thanh toán: " + order.paymentMethod().getDisplayName(), fonts.normal105);
                addMetaCell(meta, "Trạng thái: " + (order.status().name().equals("COMPLETED") ? "Đã thanh toán" : "Đã hủy"), fonts.bold105);
                addMetaCell(meta, order.promotionCode() != null ? "Mã giảm giá: " + order.promotionCode() : "", fonts.normal105);
                doc.add(meta);

                // Standard accounting line items table with STT column (pure B&W)
                PdfPTable table = new PdfPTable(new float[]{6f, 18f, 28f, 13f, 7f, 14f, 14f});
                table.setWidthPercentage(100);
                addTableHeader(table, fonts.bold10, "STT", "Mã SKU", "Tên sản phẩm", "Màu / Size", "SL", "Đơn giá", "Thành tiền");

                int idx = 1;
                int totalUnits = 0;
                for (OrderItem item : order.items()) {
                    totalUnits += item.quantity();
                    addDataCell(table, String.valueOf(idx++), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, item.sku(), fonts.normal95, Element.ALIGN_LEFT);
                    addDataCell(table, item.productName(), fonts.normal10, Element.ALIGN_LEFT);
                    addDataCell(table, item.color() + " / " + item.size(), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, String.valueOf(item.quantity()), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, vnd.format(item.unitPrice()), fonts.normal10, Element.ALIGN_RIGHT);
                    addDataCell(table, vnd.format(item.lineTotal()), fonts.normal10, Element.ALIGN_RIGHT);
                }

                // Total quantity row
                addTableTotalRow(table, fonts.bold10, "Cộng số lượng: " + totalUnits + " đôi", vnd.format(order.subtotal()) + " đ", 7);
                doc.add(table);

                // Totals & optional B&W VietQR
                PdfPTable footer = new PdfPTable(new float[]{46f, 54f});
                footer.setWidthPercentage(100);
                footer.setSpacingBefore(12);

                PdfPCell leftCell = new PdfPCell();
                leftCell.setBorder(Rectangle.NO_BORDER);
                if (order.paymentMethod() == PaymentMethod.BANK_TRANSFER && order.totalAmount().compareTo(BigDecimal.ZERO) > 0) {
                    byte[] qrBytes = vietQrGenerator.generateQrPngBytes(order.totalAmount(), order.orderCode(), 170);
                    Image qrImg = Image.getInstance(qrBytes);
                    qrImg.scaleToFit(110, 110);
                    leftCell.addElement(new Paragraph("Thông tin chuyển khoản (VietQR):", fonts.bold10));
                    leftCell.addElement(qrImg);
                    leftCell.addElement(new Paragraph("Chủ TK: " + vietQrGenerator.getAccountName(), fonts.normal95));
                    leftCell.addElement(new Paragraph("STK: " + vietQrGenerator.getAccountNo() + "  |  ND: " + order.orderCode(), fonts.normal95));
                } else if (order.note() != null && !order.note().isBlank()) {
                    leftCell.addElement(new Paragraph("Ghi chú: " + order.note(), fonts.italic10));
                }
                footer.addCell(leftCell);

                PdfPCell rightCell = new PdfPCell();
                rightCell.setBorder(Rectangle.NO_BORDER);
                addSummaryLine(rightCell, "Tạm tính:", vnd.format(order.subtotal()) + " đ", fonts.normal105);
                String discountLabel = order.promotionCode() != null
                        ? "Chiết khấu / Voucher (" + order.promotionCode() + "):"
                        : "Chiết khấu / Giảm giá:";
                addSummaryLine(rightCell, discountLabel, "-" + vnd.format(order.discountAmount()) + " đ", fonts.normal105);

                Paragraph sep = new Paragraph(" ");
                sep.setLeading(4);
                rightCell.addElement(sep);
                addSummaryLine(rightCell, "TỔNG TIỀN THANH TOÁN:", vnd.format(order.totalAmount()) + " đ", fonts.bold125);
                if (order.paymentMethod() == PaymentMethod.CASH && order.cashReceived() != null) {
                    addSummaryLine(rightCell, "Tiền khách đưa:", vnd.format(order.cashReceived()) + " đ", fonts.normal105);
                    addSummaryLine(rightCell, "Tiền thối lại:", vnd.format(order.changeAmount()) + " đ", fonts.bold105);
                }
                footer.addCell(rightCell);
                doc.add(footer);

                addSignatureBlock(doc, fonts, order.createdAt(), "Người lập hóa đơn", "Khách hàng");

                Paragraph policy = new Paragraph(
                        "Cảm ơn Quý khách đã mua sắm tại Loopy Shoe Store! Vui lòng giữ hóa đơn để được hỗ trợ đổi size trong vòng 07 ngày.",
                        fonts.italic95
                );
                policy.setAlignment(Element.ALIGN_CENTER);
                policy.setSpacingBefore(36);
                doc.add(policy);

                doc.close();
            }
        } catch (Exception ex) {
            throw new BusinessException("Lỗi xuất Hóa đơn PDF: " + ex.getMessage(), ex);
        }
    }

    public void exportPurchaseOrder(PurchaseOrder po, Path outputFile) {
        try {
            ensureParentDir(outputFile);
            FontSet fonts = loadFonts();
            DecimalFormat vnd = BarcodeLabelService.createVndFormat();

            Document doc = new Document(PageSize.A4, 40, 40, 34, 34);
            try (var out = Files.newOutputStream(outputFile)) {
                PdfWriter.getInstance(doc, out);
                doc.open();

                addStoreHeader(doc, fonts, "PHIẾU NHẬP KHO", "Số: " + po.poCode(), po.createdAt());

                PdfPTable meta = new PdfPTable(new float[]{54f, 46f});
                meta.setWidthPercentage(100);
                meta.setSpacingAfter(10);
                addMetaCell(meta, "Nhà cung cấp: " + po.supplierName() + " (" + po.supplierCode() + ")", fonts.normal105);
                addMetaCell(meta, "Trạng thái: " + po.status().name(), fonts.bold105);
                addMetaCell(meta, "Nhân viên nhập kho: " + po.employeeName() + " (" + po.employeeCode() + ")", fonts.normal105);
                addMetaCell(meta, "Ngày tạo phiếu: " + po.createdAt().format(DT_FMT), fonts.normal105);
                addMetaCell(meta, "Hoàn tất nhập lúc: " + (po.completedAt() != null ? po.completedAt().format(DT_FMT) : "Chưa hoàn tất"), fonts.normal105);
                addMetaCell(meta, "", fonts.normal105);
                doc.add(meta);

                PdfPTable table = new PdfPTable(new float[]{6f, 18f, 28f, 13f, 7f, 14f, 14f});
                table.setWidthPercentage(100);
                addTableHeader(table, fonts.bold10, "STT", "Mã SKU", "Tên sản phẩm", "Màu / Size", "SL", "Đơn giá nhập", "Thành tiền");

                int idx = 1;
                int totalUnits = 0;
                for (PurchaseOrderItem item : po.items()) {
                    totalUnits += item.quantity();
                    addDataCell(table, String.valueOf(idx++), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, item.sku(), fonts.normal95, Element.ALIGN_LEFT);
                    addDataCell(table, item.productName(), fonts.normal10, Element.ALIGN_LEFT);
                    addDataCell(table, item.color() + " / " + item.size(), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, String.valueOf(item.quantity()), fonts.normal10, Element.ALIGN_CENTER);
                    addDataCell(table, vnd.format(item.importPrice()), fonts.normal10, Element.ALIGN_RIGHT);
                    addDataCell(table, vnd.format(item.lineTotal()), fonts.normal10, Element.ALIGN_RIGHT);
                }
                addTableTotalRow(table, fonts.bold10, "Tổng cộng (" + totalUnits + " đôi)", vnd.format(po.totalAmount()) + " đ", 7);
                doc.add(table);

                Paragraph total = new Paragraph("TỔNG GIÁ TRỊ NHẬP KHO: " + vnd.format(po.totalAmount()) + " đ", fonts.bold125);
                total.setAlignment(Element.ALIGN_RIGHT);
                total.setSpacingBefore(12);
                doc.add(total);

                if (po.note() != null && !po.note().isBlank()) {
                    Paragraph note = new Paragraph("Ghi chú: " + po.note(), fonts.italic10);
                    note.setSpacingBefore(6);
                    doc.add(note);
                }

                addSignatureBlock(doc, fonts, po.createdAt(), "Người lập phiếu", "Người giao hàng / Nhà cung cấp");
                doc.close();
            }
        } catch (Exception ex) {
            throw new BusinessException("Lỗi xuất Phiếu nhập PDF: " + ex.getMessage(), ex);
        }
    }

    public void exportShiftReport(ShiftSummary summary, Path outputFile) {
        try {
            ensureParentDir(outputFile);
            FontSet fonts = loadFonts();
            DecimalFormat vnd = BarcodeLabelService.createVndFormat();
            var shift = summary.shift();

            Document doc = new Document(PageSize.A4, 40, 40, 34, 34);
            try (var out = Files.newOutputStream(outputFile)) {
                PdfWriter.getInstance(doc, out);
                doc.open();

                LocalDateTime docTime = shift.closedAt() != null ? shift.closedAt() : shift.openedAt();
                addStoreHeader(doc, fonts, "PHIẾU BÀN GIAO CA & ĐỐI SOÁT KÉT TIỀN", "Mã ca: " + shift.shiftCode(), docTime);

                PdfPTable meta = new PdfPTable(new float[]{52f, 48f});
                meta.setWidthPercentage(100);
                meta.setSpacingAfter(10);
                addMetaCell(meta, "Thu ngân trực ca: " + shift.employeeName() + " (" + shift.employeeCode() + ")", fonts.normal105);
                addMetaCell(meta, "Trạng thái ca: " + (shift.status().name().equals("OPEN") ? "Đang mở" : "Đã chốt ca"), fonts.bold105);
                addMetaCell(meta, "Thời gian mở ca: " + shift.openedAt().format(DT_FMT), fonts.normal105);
                addMetaCell(meta, "Thời gian đóng ca: " + (shift.closedAt() != null ? shift.closedAt().format(DT_FMT) : "Chưa đóng"), fonts.normal105);
                addMetaCell(meta, "Số hóa đơn hoàn thành: " + summary.completedOrders(), fonts.normal105);
                addMetaCell(meta, "Số hóa đơn đã hủy: " + summary.cancelledOrders(), fonts.normal105);
                doc.add(meta);

                PdfPTable table = new PdfPTable(new float[]{8f, 60f, 32f});
                table.setWidthPercentage(100);
                addTableHeader(table, fonts.bold10, "STT", "Khoản mục đối soát", "Số tiền (VNĐ)");

                addShiftRow(table, "1", "Tiền mặt đầu ca", vnd.format(shift.openingCash()) + " đ", fonts.normal105);
                addShiftRow(table, "2", "Doanh thu tiền mặt trong ca", vnd.format(summary.cashSales()) + " đ", fonts.normal105);
                addShiftRow(table, "3", "Doanh thu chuyển khoản (VietQR)", vnd.format(summary.bankTransferSales()) + " đ", fonts.normal105);
                addShiftRow(table, "4", "Doanh thu thanh toán thẻ", vnd.format(summary.cardSales()) + " đ", fonts.normal105);
                addShiftRow(table, "5", "Tổng doanh thu trong ca", vnd.format(summary.totalRevenue()) + " đ", fonts.bold105);
                addShiftRow(table, "6", "Tiền mặt lý thuyết trong két (Mục 1 + Mục 2)", vnd.format(summary.expectedCash()) + " đ", fonts.bold105);
                addShiftRow(table, "7", "Tiền mặt thực đếm cuối ca",
                        shift.actualCash() != null ? vnd.format(shift.actualCash()) + " đ" : "Chưa chốt", fonts.bold105);
                addShiftRow(table, "8", "CHÊNH LỆCH KÉT (Thực đếm - Lý thuyết)",
                        shift.variance() != null ? vnd.format(shift.variance()) + " đ" : "0 đ", fonts.bold11);
                doc.add(table);

                if (shift.note() != null && !shift.note().isBlank()) {
                    Paragraph note = new Paragraph("Ghi chú bàn giao: " + shift.note(), fonts.italic10);
                    note.setSpacingBefore(10);
                    doc.add(note);
                }

                addSignatureBlock(doc, fonts, docTime, "Thu ngân bàn giao", "Quản lý xác nhận");
                doc.close();
            }
        } catch (Exception ex) {
            throw new BusinessException("Lỗi xuất Phiếu chốt ca PDF: " + ex.getMessage(), ex);
        }
    }

    private record FontSet(
            Font normal95, Font normal10, Font normal105,
            Font bold10, Font bold105, Font bold11, Font bold125, Font title17,
            Font italic95, Font italic10
    ) {
    }

    private static FontSet loadFonts() throws Exception {
        BaseFont bfReg = BarcodeLabelService.loadClasspathFont(FONT_REGULAR, "SVN-Regular-Report.ttf");
        BaseFont bfBold = BarcodeLabelService.loadClasspathFont(FONT_BOLD, "SVN-Bold-Report.ttf");
        BaseFont bfItalic = BarcodeLabelService.loadClasspathFont(FONT_ITALIC, "SVN-Italic-Report.ttf");
        return new FontSet(
                new Font(bfReg, 9.5f, Font.NORMAL, INK_BLACK),
                new Font(bfReg, 10f, Font.NORMAL, INK_BLACK),
                new Font(bfReg, 10.5f, Font.NORMAL, INK_BLACK),
                new Font(bfBold, 10f, Font.NORMAL, INK_BLACK),
                new Font(bfBold, 10.5f, Font.NORMAL, INK_BLACK),
                new Font(bfBold, 11f, Font.NORMAL, INK_BLACK),
                new Font(bfBold, 12.5f, Font.NORMAL, INK_BLACK),
                new Font(bfBold, 17f, Font.NORMAL, INK_BLACK),
                new Font(bfItalic, 9.5f, Font.NORMAL, INK_BLACK),
                new Font(bfItalic, 10f, Font.NORMAL, INK_BLACK)
        );
    }

    private static void addStoreHeader(Document doc, FontSet fonts, String documentTitle, String docCode, LocalDateTime dateTime) throws Exception {
        Paragraph store = new Paragraph(STORE_NAME, fonts.bold125);
        store.setAlignment(Element.ALIGN_LEFT);
        doc.add(store);

        Paragraph addr = new Paragraph(STORE_ADDRESS, fonts.normal95);
        addr.setSpacingBefore(2);
        doc.add(addr);

        Paragraph contact = new Paragraph(STORE_CONTACT, fonts.normal95);
        contact.setSpacingAfter(6);
        doc.add(contact);

        LineSeparator rule = new LineSeparator(0.8f, 100f, INK_BLACK, Element.ALIGN_CENTER, -2);
        doc.add(new Chunk(rule));

        Paragraph title = new Paragraph(documentTitle, fonts.title17);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingBefore(12);
        doc.add(title);

        Paragraph sub = new Paragraph(
                docCode + "   —   Ngày " + dateTime.getDayOfMonth()
                        + " tháng " + dateTime.getMonthValue()
                        + " năm " + dateTime.getYear(),
                fonts.italic10
        );
        sub.setAlignment(Element.ALIGN_CENTER);
        sub.setSpacingBefore(3);
        sub.setSpacingAfter(12);
        doc.add(sub);
    }

    private static void addMetaCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPaddingBottom(4);
        table.addCell(cell);
    }

    private static void addTableHeader(PdfPTable table, Font font, String... headers) {
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, font));
            cell.setBackgroundColor(Color.WHITE);
            cell.setBorderColor(BORDER_BLACK);
            cell.setBorderWidthTop(1.0f);
            cell.setBorderWidthBottom(1.0f);
            cell.setBorderWidthLeft(0.5f);
            cell.setBorderWidthRight(0.5f);
            cell.setPaddingTop(6);
            cell.setPaddingBottom(6);
            cell.setPaddingLeft(4);
            cell.setPaddingRight(4);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(cell);
        }
    }

    private static void addDataCell(PdfPTable table, String text, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "", font));
        cell.setBackgroundColor(Color.WHITE);
        cell.setBorderColor(BORDER_BLACK);
        cell.setBorderWidth(0.5f);
        cell.setPaddingTop(5);
        cell.setPaddingBottom(5);
        cell.setPaddingLeft(5);
        cell.setPaddingRight(5);
        cell.setHorizontalAlignment(alignment);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(cell);
    }

    private static void addShiftRow(PdfPTable table, String stt, String label, String value, Font font) {
        addDataCell(table, stt, font, Element.ALIGN_CENTER);
        addDataCell(table, label, font, Element.ALIGN_LEFT);
        addDataCell(table, value, font, Element.ALIGN_RIGHT);
    }

    private static void addTableTotalRow(PdfPTable table, Font font, String leftLabel, String rightValue, int totalCols) {
        PdfPCell left = new PdfPCell(new Phrase(leftLabel, font));
        left.setColspan(totalCols - 1);
        left.setBackgroundColor(Color.WHITE);
        left.setBorderColor(BORDER_BLACK);
        left.setBorderWidthTop(0.9f);
        left.setBorderWidthBottom(1.0f);
        left.setBorderWidthLeft(0.5f);
        left.setBorderWidthRight(0.5f);
        left.setPadding(6);
        left.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(left);

        PdfPCell right = new PdfPCell(new Phrase(rightValue, font));
        right.setBackgroundColor(Color.WHITE);
        right.setBorderColor(BORDER_BLACK);
        right.setBorderWidthTop(0.9f);
        right.setBorderWidthBottom(1.0f);
        right.setBorderWidthLeft(0.5f);
        right.setBorderWidthRight(0.5f);
        right.setPadding(6);
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(right);
    }

    private static void addSummaryLine(PdfPCell container, String label, String value, Font font) {
        Paragraph p = new Paragraph();
        p.setAlignment(Element.ALIGN_RIGHT);
        p.add(new Chunk(label + "  ", font));
        p.add(new Chunk(value, font));
        p.setSpacingAfter(4);
        container.addElement(p);
    }

    private static void addSignatureBlock(Document doc, FontSet fonts, LocalDateTime dateTime,
                                          String leftTitle, String rightTitle) throws Exception {
        Paragraph dateLine = new Paragraph(
                "TP. Hồ Chí Minh, ngày " + dateTime.getDayOfMonth()
                        + " tháng " + dateTime.getMonthValue()
                        + " năm " + dateTime.getYear(),
                fonts.italic10
        );
        dateLine.setAlignment(Element.ALIGN_RIGHT);
        dateLine.setSpacingBefore(22);
        doc.add(dateLine);

        PdfPTable sig = new PdfPTable(2);
        sig.setWidthPercentage(100);
        sig.setSpacingBefore(8);
        addSignatureCell(sig, leftTitle, fonts);
        addSignatureCell(sig, rightTitle, fonts);
        doc.add(sig);
    }

    private static void addSignatureCell(PdfPTable table, String title, FontSet fonts) {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        Paragraph p1 = new Paragraph(title, fonts.bold105);
        p1.setAlignment(Element.ALIGN_CENTER);
        Paragraph p2 = new Paragraph("(Ký, ghi rõ họ tên)", fonts.italic95);
        p2.setAlignment(Element.ALIGN_CENTER);
        cell.addElement(p1);
        cell.addElement(p2);
        table.addCell(cell);
    }

    private static void ensureParentDir(Path file) throws Exception {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
    }
}
