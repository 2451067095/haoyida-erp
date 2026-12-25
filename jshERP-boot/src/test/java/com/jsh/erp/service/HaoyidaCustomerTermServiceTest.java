package com.jsh.erp.service;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;

public class HaoyidaCustomerTermServiceTest {

    @Test
    public void dueDateAddsNaturalDaysAcrossMonthEnd() {
        HaoyidaCustomerTermService service = new HaoyidaCustomerTermService();
        assertEquals(LocalDate.of(2027, 1, 24), service.dueDate(LocalDate.of(2026, 12, 25), 30));
    }

    @Test
    public void dueDateWithZeroGraceDaysIsBillDate() {
        HaoyidaCustomerTermService service = new HaoyidaCustomerTermService();
        assertEquals(LocalDate.of(2026, 12, 25), service.dueDate(LocalDate.of(2026, 12, 25), 0));
    }
}
