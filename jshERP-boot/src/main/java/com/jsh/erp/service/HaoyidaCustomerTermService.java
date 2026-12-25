package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * HaoyiDa extension: customer credit limit and payment-term metadata (v0.1).
 *
 * <p>This slice only stores/reads the terms and expands a bill date by the
 * configured number of days. It does not yet block a sale order that exceeds
 * the credit limit or create accounting due dates automatically.</p>
 */
@Service
public class HaoyidaCustomerTermService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    public Map<String, Object> get(Long tenantId, Long customerId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, customer_id AS customerId, credit_limit AS creditLimit, " +
                        "grace_days AS graceDays, enabled " +
                        "FROM jsh_haoyida_customer_term WHERE tenant_id = ? AND customer_id = ?",
                tenantId, customerId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        Object enabled = row.get("enabled");
        if (enabled instanceof Number) {
            row.put("enabled", ((Number) enabled).intValue() == 1);
        }
        return row;
    }

    public List<Map<String, Object>> list(Long tenantId) {
        return jdbcTemplate.queryForList(
                "SELECT id, customer_id AS customerId, credit_limit AS creditLimit, " +
                        "grace_days AS graceDays, enabled " +
                        "FROM jsh_haoyida_customer_term WHERE tenant_id = ? ORDER BY customer_id",
                tenantId);
    }

    public void save(Long tenantId, Long customerId, BigDecimal creditLimit, Integer graceDays,
                     Integer enabled, Long userId) {
        Integer customers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_supplier WHERE id = ? AND tenant_id = ? AND delete_flag <> '1'",
                Integer.class, customerId, tenantId);
        if (customers == null || customers == 0) {
            throw new IllegalArgumentException("客户不存在或不属于当前租户");
        }
        jdbcTemplate.update(
                "INSERT INTO jsh_haoyida_customer_term " +
                        "(tenant_id, customer_id, credit_limit, grace_days, enabled, created_by) " +
                        "VALUES (?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE credit_limit = VALUES(credit_limit), " +
                        "grace_days = VALUES(grace_days), enabled = VALUES(enabled), updated_at = CURRENT_TIMESTAMP",
                tenantId, customerId, creditLimit, graceDays, enabled, userId);
    }

    public LocalDate dueDate(LocalDate billDate, int graceDays) {
        return billDate.plusDays(graceDays);
    }
}
