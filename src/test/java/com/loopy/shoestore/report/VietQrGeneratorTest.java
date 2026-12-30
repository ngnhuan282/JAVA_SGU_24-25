package com.loopy.shoestore.report;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VietQrGeneratorTest {

    @Test
    void crc16Ccitt_matchesStandardReferenceVector() {
        // Official CRC-16/CCITT-FALSE reference check value for ASCII "123456789" is 0x29B1
        assertEquals("29B1", VietQrGenerator.computeCrc16Ccitt("123456789"));
    }

    @Test
    void buildPayload_containsValidEmvcoFieldsAndChecksum() {
        VietQrGenerator generator = new VietQrGenerator("970422", "0123456789", "LOOPY SHOE STORE");
        String payload = generator.buildPayload(new BigDecimal("1750000.00"), "HD-20261230-001");

        assertTrue(payload.startsWith("000201010212"));
        assertTrue(payload.contains("A000000727"));
        assertTrue(payload.contains("970422"));
        assertTrue(payload.contains("0123456789"));
        assertTrue(payload.contains("5303704"));
        assertTrue(payload.contains("54071750000"));
        assertTrue(payload.contains("5802VN"));
        assertTrue(payload.contains("HD-20261230-001"));

        String bodyWithoutCrc = payload.substring(0, payload.length() - 4);
        String actualCrc = payload.substring(payload.length() - 4);
        assertEquals(VietQrGenerator.computeCrc16Ccitt(bodyWithoutCrc), actualCrc);
    }

    @Test
    void generateQrImageAndPngBytes_produceValidImage() {
        VietQrGenerator generator = new VietQrGenerator("970422", "0123456789", "LOOPY SHOE STORE");
        BufferedImage img = generator.generateQrImage(new BigDecimal("500000"), "HD-TEST-001", 200);
        assertNotNull(img);
        assertEquals(200, img.getWidth());
        assertEquals(200, img.getHeight());

        byte[] png = generator.generateQrPngBytes(new BigDecimal("500000"), "HD-TEST-001", 200);
        assertTrue(png.length > 200);
        // PNG signature: 89 50 4E 47
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 0x50, png[1]);
        assertEquals((byte) 0x4E, png[2]);
        assertEquals((byte) 0x47, png[3]);
    }
}
