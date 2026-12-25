package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HaoyiDa order direct-cost records for the contribution-profit calculator.
 * Only fixed contribution-cost categories are stored; this is not an
 * accounting voucher or a final-net-profit ledger.
 */
@Service
public class HaoyidaOrderCostService {

    public static final List<String> COST_TYPES = Arrays.asList(
            "delivery", "packaging", "commission", "gift", "other");

    @Resource
    private JdbcTemplate jdbcTemplate;

    public List<Map<String, Object>> listBySalesOutNumber(Long tenantId, String salesOutNumber) {
        Long salesOutId = findSalesOutId(tenantId, salesOutNumber);
        return jdbcTemplate.queryForList(
                "SELECT id, tenant_id AS tenantId, sales_out_id AS salesOutId, cost_type AS costType, " +
                        "amount, remark, enabled, created_by AS createdBy, created_at AS createdAt, updated_at AS updatedAt " +
                        "FROM jsh_haoyida_order_cost WHERE tenant_id=? AND sales_out_id=? ORDER BY id",
                tenantId, salesOutId);
    }

    public Map<String, BigDecimal> enabledAmountsByType(Long tenantId, Long salesOutId) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        for (String type : COST_TYPES) {
            amounts.put(type, BigDecimal.ZERO);
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT cost_type, amount FROM jsh_haoyida_order_cost " +
                        "WHERE tenant_id=? AND sales_out_id=? AND enabled=1",
                tenantId, salesOutId);
        for (Map<String, Object> row : rows) {
            String type = String.valueOf(row.get("cost_type"));
            if (amounts.containsKey(type)) {
                amounts.put(type, decimal(row.get("amount")));
            }
        }
        return amounts;
    }

    public Map<String, Object> save(Long tenantId, Long userId, String salesOutNumber, String costType,
                                    BigDecimal amount, String remark, Integer enabled) {
        Long salesOutId = findSalesOutId(tenantId, salesOutNumber);
        if (costType == null || !COST_TYPES.contains(costType.trim())) {
            throw new IllegalArgumentException("costType 必须是 delivery/packaging/commission/gift/other");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("amount 必须大于或等于0");
        }
        if (remark != null && remark.length() > 200) {
            throw new IllegalArgumentException("remark 不能超过200个字符");
        }
        if (enabled == null) {
            enabled = 1;
        }
        if (enabled != 0 && enabled != 1) {
            throw new IllegalArgumentException("enabled 只能是0或1");
        }
        String normalized = costType.trim();
        jdbcTemplate.update(
                "INSERT INTO jsh_haoyida_order_cost " +
                        "(tenant_id, sales_out_id, cost_type, amount, remark, enabled, created_by) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE amount=VALUES(amount), remark=VALUES(remark), " +
                        "enabled=VALUES(enabled), updated_at=CURRENT_TIMESTAMP",
                tenantId, salesOutId, normalized, amount, remark, enabled, userId);
        return jdbcTemplate.queryForMap(
                "SELECT id, tenant_id AS tenantId, sales_out_id AS salesOutId, cost_type AS costType, " +
                        "amount, remark, enabled, created_by AS createdBy, created_at AS createdAt, updated_at AS updatedAt " +
                        "FROM jsh_haoyida_order_cost WHERE tenant_id=? AND sales_out_id=? AND cost_type=?",
                tenantId, salesOutId, normalized);
    }

    private Long findSalesOutId(Long tenantId, String salesOutNumber) {
        if (tenantId == null || salesOutNumber == null || salesOutNumber.trim().isEmpty()) {
            throw new IllegalArgumentException("salesOutNumber 不能为空");
        }
        List<Long> ids = jdbcTemplate.query(
                "SELECT id FROM jsh_depot_head WHERE tenant_id=? AND number=? AND type='出库' AND sub_type='销售' " +
                        "AND IFNULL(delete_flag,'0')<>'1' ORDER BY id DESC LIMIT 1",
                new Object[]{tenantId, salesOutNumber.trim()},
                (rs, rowNum) -> rs.getLong(1));
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("销售出库不存在或不属于当前租户");
        }
        return ids.get(0);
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
