package com.loopy.shoestore.report;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.loopy.shoestore.common.BusinessException;
import com.loopy.shoestore.config.AppConfig;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Map;

/**
 * Offline EMVCo / Napas 247 VietQR payload and image generator (with CRC16-CCITT checksum).
 * Requires zero external API calls and works reliably inside offline/internal store networks.
 */
public class VietQrGenerator {

    private static final String NAPAS_GUID = "A000000727";
    private static final String SERVICE_ACCOUNT_TRANSFER = "QRIBFTTA";

    private final String bankBin;
    private final String accountNo;
    private final String accountName;

    public VietQrGenerator(AppConfig config) {
        this(config.getVietQrBankBin(), config.getVietQrAccountNo(), config.getVietQrAccountName());
    }

    public VietQrGenerator(String bankBin, String accountNo, String accountName) {
        this.bankBin = bankBin;
        this.accountNo = accountNo;
        this.accountName = accountName;
    }

    public String getBankBin() {
        return bankBin;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public String getAccountName() {
        return accountName;
    }

    /**
     * Builds a standards-compliant EMVCo VietQR payload string with CRC16-CCITT (tag 63).
     */
    public String buildPayload(BigDecimal amountVnd, String reference) {
        boolean hasAmount = amountVnd != null && amountVnd.compareTo(BigDecimal.ZERO) > 0;
        StringBuilder sb = new StringBuilder();

        // 00: Payload Format Indicator, 01: Point of Initiation (12 = dynamic, 11 = static)
        sb.append(tlv("00", "01"));
        sb.append(tlv("01", hasAmount ? "12" : "11"));

        // 38: Merchant Account Information (Napas 247 IBFT)
        String beneficiaryInfo = tlv("00", bankBin) + tlv("01", accountNo);
        String napasBlock = tlv("00", NAPAS_GUID)
                + tlv("01", beneficiaryInfo)
                + tlv("02", SERVICE_ACCOUNT_TRANSFER);
        sb.append(tlv("38", napasBlock));

        // 53: Currency VND (704)
        sb.append(tlv("53", "704"));

        // 54: Transaction Amount (integer VND)
        if (hasAmount) {
            String amountStr = amountVnd.setScale(0, RoundingMode.HALF_UP).toPlainString();
            sb.append(tlv("54", amountStr));
        }

        // 58: Country Code
        sb.append(tlv("58", "VN"));

        // 62: Additional Data Field (08 = Purpose / Transfer Description)
        String cleanRef = sanitizeReference(reference);
        if (!cleanRef.isEmpty()) {
            sb.append(tlv("62", tlv("08", cleanRef)));
        }

        // 63: CRC16-CCITT checksum over payload including "6304"
        String payloadForCrc = sb + "6304";
        String crcHex = computeCrc16Ccitt(payloadForCrc);
        return payloadForCrc + crcHex;
    }

    public BufferedImage generateQrImage(BigDecimal amountVnd, String reference, int sizePx) {
        String payload = buildPayload(amountVnd, reference);
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.CHARACTER_SET, "UTF-8",
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 1
            );
            BitMatrix matrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
            return MatrixToImageWriter.toBufferedImage(matrix);
        } catch (WriterException e) {
            throw new BusinessException("Không thể tạo mã QR VietQR: " + e.getMessage(), e);
        }
    }

    public byte[] generateQrPngBytes(BigDecimal amountVnd, String reference, int sizePx) {
        BufferedImage img = generateQrImage(amountVnd, reference, sizePx);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "PNG", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException("Lỗi chuyển đổi ảnh QR sang PNG: " + e.getMessage(), e);
        }
    }

    /**
     * Computes CRC-16/CCITT-FALSE (poly=0x1021, init=0xFFFF) uppercase 4-hex string.
     */
    public static String computeCrc16Ccitt(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = (crc << 1) ^ 0x1021;
                } else {
                    crc <<= 1;
                }
                crc &= 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }

    private static String tlv(String tag, String value) {
        return String.format("%s%02d%s", tag, value.length(), value);
    }

    private static String sanitizeReference(String ref) {
        if (ref == null || ref.isBlank()) {
            return "";
        }
        String replaced = ref.replace('Đ', 'D').replace('đ', 'd');
        String ascii = Normalizer.normalize(replaced, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("[^A-Za-z0-9\\s-]", "")
                .trim();
        return ascii.length() <= 25 ? ascii : ascii.substring(0, 25);
    }
}
