package com.loopy.shoestore.report;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.Code128Writer;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.common.ValidationException;
import com.loopy.shoestore.domain.ProductVariant;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/**
 * Generates printable A4 PDF sheets of Code128 barcode labels for shoeboxes.
 */
public class BarcodeLabelService {

    private static final String FONT_REGULAR = "/fonts/SVN-Times New Roman.ttf";
    private static final String FONT_BOLD = "/fonts/SVN-Times New Roman Bold.ttf";

    public record LabelRequest(ProductVariant variant, int copies) {
    }

    public void exportBarcodeLabels(List<LabelRequest> requests, Path outputFile) {
        if (requests == null || requests.isEmpty()) {
            throw new ValidationException("Vui lòng chọn ít nhất 1 biến thể giày để in tem mã vạch.");
        }

        try {
            if (outputFile.getParent() != null) {
                Files.createDirectories(outputFile.getParent());
            }

            BaseFont bfRegular = loadClasspathFont(FONT_REGULAR, "SVN-Regular-Label.ttf");
            BaseFont bfBold = loadClasspathFont(FONT_BOLD, "SVN-Bold-Label.ttf");
            Font fName = new Font(bfBold, 10, Font.NORMAL, Color.BLACK);
            Font fSpec = new Font(bfRegular, 9, Font.NORMAL, Color.BLACK);
            Font fPrice = new Font(bfBold, 11, Font.NORMAL, Color.BLACK);
            Font fSku = new Font(bfRegular, 8, Font.NORMAL, Color.BLACK);

            DecimalFormat priceFmt = createVndFormat();

            Document document = new Document(PageSize.A4, 24, 24, 24, 24);
            try (var out = Files.newOutputStream(outputFile)) {
                PdfWriter.getInstance(document, out);
                document.open();

                PdfPTable grid = new PdfPTable(3);
                grid.setWidthPercentage(100);
                grid.setSpacingBefore(4);

                int cellCount = 0;
                for (LabelRequest req : requests) {
                    int copies = Math.max(1, Math.min(req.copies(), 60));
                    ProductVariant v = req.variant();
                    byte[] barcodePng = renderCode128Png(v.barcode(), 260, 56);

                    for (int c = 0; c < copies; c++) {
                        PdfPCell cell = new PdfPCell();
                        cell.setPadding(8);
                        cell.setBorderColor(Color.BLACK);
                        cell.setBorderWidth(0.6f);
                        cell.setHorizontalAlignment(Element.ALIGN_CENTER);

                        Paragraph title = new Paragraph(v.productName(), fName);
                        title.setAlignment(Element.ALIGN_CENTER);
                        cell.addElement(title);

                        Paragraph spec = new Paragraph(
                                v.brandName() + " | Màu: " + v.color() + " | Size: " + v.size(),
                                fSpec
                        );
                        spec.setAlignment(Element.ALIGN_CENTER);
                        cell.addElement(spec);

                        Paragraph price = new Paragraph(priceFmt.format(v.sellingPrice()) + "đ", fPrice);
                        price.setAlignment(Element.ALIGN_CENTER);
                        price.setSpacingBefore(2);
                        price.setSpacingAfter(4);
                        cell.addElement(price);

                        Image img = Image.getInstance(barcodePng);
                        img.scaleToFit(145, 38);
                        img.setAlignment(Element.ALIGN_CENTER);
                        cell.addElement(img);

                        Paragraph skuLine = new Paragraph(v.sku() + " / " + v.barcode(), fSku);
                        skuLine.setAlignment(Element.ALIGN_CENTER);
                        skuLine.setSpacingBefore(2);
                        cell.addElement(skuLine);

                        grid.addCell(cell);
                        cellCount++;
                    }
                }

                // Pad incomplete last row with empty borderless cells so PdfPTable renders properly
                while (cellCount % 3 != 0) {
                    PdfPCell empty = new PdfPCell();
                    empty.setBorder(Rectangle.NO_BORDER);
                    grid.addCell(empty);
                    cellCount++;
                }

                document.add(grid);
                document.close();
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException("Lỗi xuất file PDF tem mã vạch: " + ex.getMessage(), ex);
        }
    }

    public static byte[] renderCode128Png(String value, int width, int height) {
        try {
            BitMatrix matrix = new Code128Writer().encode(value, BarcodeFormat.CODE_128, width, height);
            BufferedImage image = MatrixToImageWriter.toBufferedImage(matrix);
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                ImageIO.write(image, "PNG", baos);
                return baos.toByteArray();
            }
        } catch (Exception e) {
            throw new BusinessException("Không thể sinh mã vạch Code128 cho '" + value + "': " + e.getMessage(), e);
        }
    }

    static BaseFont loadClasspathFont(String resourcePath, String fontAlias) throws IOException {
        try (InputStream is = BarcodeLabelService.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("Font resource not found on classpath: " + resourcePath);
            }
            byte[] bytes = is.readAllBytes();
            return BaseFont.createFont(fontAlias, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, BaseFont.CACHED, bytes, null);
        }
    }

    static DecimalFormat createVndFormat() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.of("vi", "VN"));
        symbols.setGroupingSeparator('.');
        return new DecimalFormat("#,##0", symbols);
    }
}
