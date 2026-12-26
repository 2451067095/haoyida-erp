package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manual period operating-expense registration for HaoyiDa v0.1.
 * These are company-period expenses, not per-order direct costs, and this
 * service does not calculate a final accounting net profit.
 */
@Service
public class HaoyidaOperatingExpenseService {

    public static final List<String> CATEGORIES = Arrays.asList(
            "salary", "promotion", "advertising", "warehouse_rent", "utilities",
            "vehicle", "delivery", "office", "sample", "courier", "other");

    @Resource
    private JdbcTemplate jdbcTemplate;

    public List<Map<String, Object>> list(Long tenantId, Long companyId, LocalDate beginDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        return jdbcTemplate.queryForList(
                "SELECT id, tenant_id AS tenantId, company_id AS companyId, expense_date AS expenseDate, category, amount, remark, " +
                        "enabled, created_by AS createdBy, created_at AS createdAt, updated_at AS updatedAt " +
                        "FROM jsh_haoyida_operating_expense WHERE tenant_id=? AND company_id=? AND enabled=1 " +
                        "AND expense_date>=? AND expense_date<=? ORDER BY expense_date DESC, id DESC",
                tenantId, companyId, Date.valueOf(begin), Date.valueOf(end));
    }

    public Map<String, Object> summary(Long tenantId, Long companyId, LocalDate beginDate, LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(
                "SELECT category, COALESCE(SUM(amount),0) AS amount, COUNT(*) AS rowCount " +
                        "FROM jsh_haoyida_operating_expense WHERE tenant_id=? AND company_id=? AND enabled=1 " +
                        "AND expense_date>=? AND expense_date<=? GROUP BY category ORDER BY category",
                tenantId, companyId, Date.valueOf(begin), Date.valueOf(end));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        long rowCount = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal amount = decimal(r.get("amount"));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("category", r.get("category"));
            row.put("amount", amount);
            row.put("rowCount", ((Number) r.get("rowCount")).longValue());
            rows.add(row);
            total = total.add(amount);
            rowCount += ((Number) r.get("rowCount")).longValue();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("companyId", companyId);
        result.put("rows", rows);
        result.put("totalAmount", total);
        result.put("rowCount", rowCount);
        result.put("finalNetProfit", false);
        result.put("scope", "企业经营期间费用登记汇总（未与订单贡献利润相减，非企业最终净利润）");
        return result;
    }

    public Map<String, Object> save(Long tenantId, Long companyId, Long userId, LocalDate expenseDate, String category,
                                    BigDecimal amount, String remark) {
        Integer companies = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_haoyida_company WHERE id=? AND tenant_id=? AND enabled=1",
                Integer.class, companyId, tenantId);
        if (companies == null || companies == 0) {
            throw new IllegalArgumentException("公司不存在、已停用或不属于当前租户");
        }
        if (expenseDate == null) {
            throw new IllegalArgumentException("expenseDate 不能为空");
        }
        if (category == null || !CATEGORIES.contains(category.trim())) {
            throw new IllegalArgumentException("category 不在允许的经营费用类别中");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount 必须大于0");
        }
        if (remark != null && remark.length() > 200) {
            throw new IllegalArgumentException("remark 不能超过200个字符");
        }
        String normalized = category.trim();
        jdbcTemplate.update(
                "INSERT INTO jsh_haoyida_operating_expense " +
                        "(tenant_id, company_id, expense_date, category, amount, remark, created_by) VALUES (?,?,?,?,?,?,?)",
                tenantId, companyId, Date.valueOf(expenseDate), normalized, amount, remark, userId);
        return jdbcTemplate.queryForMap(
                "SELECT id, tenant_id AS tenantId, company_id AS companyId, expense_date AS expenseDate, category, amount, remark, " +
                        "enabled, created_by AS createdBy, created_at AS createdAt " +
                        "FROM jsh_haoyida_operating_expense WHERE tenant_id=? ORDER BY id DESC LIMIT 1",
                tenantId);
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        return new BigDecimal(value.toString());
    }
}
