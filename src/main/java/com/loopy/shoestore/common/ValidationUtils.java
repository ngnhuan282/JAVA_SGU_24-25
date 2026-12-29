package com.loopy.shoestore.common;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Shared domain validation and normalization utilities.
 */
public final class ValidationUtils {

    private static final Pattern VN_PHONE_PATTERN = Pattern.compile("^0[1-9]\\d{8,9}$");
    private static final Pattern PERSON_NAME_PATTERN = Pattern.compile("^[\\p{L}][\\p{L}\\s'.-]{0,119}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");
    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private ValidationUtils() {
    }

    public static String requireNonBlank(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(fieldLabel + " không được để trống.");
        }
        return value.trim();
    }

    public static String requirePersonName(String value, String fieldLabel) {
        String trimmed = requireNonBlank(value, fieldLabel).replaceAll("\\s+", " ");
        if (!PERSON_NAME_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException(fieldLabel + " chỉ được chứa chữ cái và khoảng trắng (không chứa số).");
        }
        return trimmed;
    }

    public static String requirePhone(String value) {
        String trimmed = requireNonBlank(value, "Số điện thoại");
        if (!VN_PHONE_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException("Số điện thoại phải bắt đầu bằng 0 và gồm 10–11 chữ số.");
        }
        return trimmed;
    }

    public static String validateOptionalEmail(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (!EMAIL_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException("Email không đúng định dạng.");
        }
        return trimmed;
    }

    public static String requireUsername(String value) {
        String trimmed = requireNonBlank(value, "Tên đăng nhập");
        if (!USERNAME_PATTERN.matcher(trimmed).matches()) {
            throw new ValidationException("Tên đăng nhập phải từ 3–50 ký tự (chữ cái, số, '.', '_', '-').");
        }
        return trimmed;
    }

    public static String requirePassword(String value) {
        if (value == null || value.length() < 6) {
            throw new ValidationException("Mật khẩu phải có ít nhất 6 ký tự.");
        }
        return value;
    }

    public static BigDecimal requireNonNegativeAmount(BigDecimal value, String fieldLabel) {
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new ValidationException(fieldLabel + " phải lớn hơn hoặc bằng 0.");
        }
        return value;
    }

    public static BigDecimal requirePositiveAmount(BigDecimal value, String fieldLabel) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException(fieldLabel + " phải lớn hơn 0.");
        }
        return value;
    }

    public static int requireShoeSize(int size) {
        if (size < 20 || size > 55) {
            throw new ValidationException("Kích thước giày phải nằm trong khoảng 20–55.");
        }
        return size;
    }

    /**
     * Converts Vietnamese text to uppercase ASCII token suitable for SKU generation.
     * Example: "Trắng" -> "TRANG", "Đen" -> "DEN".
     */
    public static String toAsciiToken(String input, int maxLen) {
        if (input == null || input.isBlank()) {
            return "STD";
        }
        String replaced = input.replace('Đ', 'D').replace('đ', 'd');
        String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String ascii = DIACRITICS_PATTERN.matcher(normalized)
                .replaceAll("")
                .replaceAll("[^A-Za-z0-9]", "")
                .toUpperCase();
        if (ascii.isEmpty()) {
            return "STD";
        }
        return ascii.length() <= maxLen ? ascii : ascii.substring(0, maxLen);
    }
}
