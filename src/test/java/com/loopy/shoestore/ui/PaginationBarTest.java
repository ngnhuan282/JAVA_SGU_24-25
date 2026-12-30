package com.loopy.shoestore.ui;

import com.loopy.shoestore.ui.common.PaginationBar;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaginationBarTest {

    @Test
    void sliceListAndNavigation_handlesMultiplePagesAndClampingCleanly() {
        AtomicInteger callbackCount = new AtomicInteger();
        PaginationBar bar = new PaginationBar(15, callbackCount::incrementAndGet);

        List<Integer> data = IntStream.rangeClosed(1, 35).boxed().toList();

        List<Integer> page1 = bar.sliceList(data);
        assertEquals(15, page1.size());
        assertEquals(1, page1.get(0));
        assertEquals(15, page1.get(14));
        assertEquals(3, bar.getTotalPages());
        assertEquals(35, bar.getTotalElements());

        bar.goToPage(1);
        assertEquals(1, callbackCount.get());
        List<Integer> page2 = bar.sliceList(data);
        assertEquals(15, page2.size());
        assertEquals(16, page2.get(0));
        assertEquals(30, page2.get(14));

        bar.goToPage(2);
        List<Integer> page3 = bar.sliceList(data);
        assertEquals(5, page3.size());
        assertEquals(31, page3.get(0));
        assertEquals(35, page3.get(4));

        // Clamping beyond bounds does not crash or change current page
        bar.goToPage(99);
        assertEquals(2, bar.getCurrentPage());
        bar.resetToFirstPage();
        assertEquals(0, bar.getCurrentPage());
    }
}
