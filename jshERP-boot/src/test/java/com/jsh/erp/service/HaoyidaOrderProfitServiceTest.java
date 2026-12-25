package com.jsh.erp.service;

import org.junit.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HaoyidaOrderProfitServiceTest {

    @Test
    public void acceptanceExampleYieldsGross100Margin20Contribution60() {
        HaoyidaOrderProfitService service = new HaoyidaOrderProfitService();
        Map<String, Object> result = service.calculate(
                new BigDecimal("500"), new BigDecimal("400"),
                new BigDecimal("30"), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("10"));
        assertDecimal("100", result.get("productGrossProfit"));
        assertDecimal("20.00", result.get("grossMarginPercent"));
        assertDecimal("40", result.get("totalDirectFees"));
        assertDecimal("60", result.get("contributionProfit"));
        assertEquals(Boolean.FALSE, result.get("finalNetProfit"));
        assertEquals("订单贡献利润（非企业最终净利润）", result.get("profitScope"));
    }

    @Test
    public void zeroRevenueHasNoMarginInsteadOfDivisionError() {
        HaoyidaOrderProfitService service = new HaoyidaOrderProfitService();
        Map<String, Object> result = service.calculate(
                BigDecimal.ZERO, new BigDecimal("10"), null, null, null, null, null);
        assertNull(result.get("grossMarginPercent"));
        assertDecimal("-10", result.get("contributionProfit"));
        assertEquals(Boolean.FALSE, result.get("finalNetProfit"));
    }

    @Test
    public void negativeDirectFeeIsRejected() {
        HaoyidaOrderProfitService service = new HaoyidaOrderProfitService();
        boolean rejected = false;
        try {
            service.calculate(new BigDecimal("500"), new BigDecimal("400"),
                    new BigDecimal("-1"), null, null, null, null);
        } catch (IllegalArgumentException expected) {
            rejected = true;
            assertTrue(expected.getMessage().contains("配送费用"));
        }
        assertTrue(rejected);
    }

    private void assertDecimal(String expected, Object actual) {
        assertTrue("expected BigDecimal but got " + actual, actual instanceof BigDecimal);
        assertEquals(0, new BigDecimal(expected).compareTo((BigDecimal) actual));
    }
}
