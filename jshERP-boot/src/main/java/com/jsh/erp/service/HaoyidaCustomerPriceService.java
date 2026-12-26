package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * HaoyiDa extension: explicit customer sales price by material and UOM.
 *
 * <p>The upstream "last customer price" behaviour stays untouched. This table is
 * consulted first only when the caller asks for a customer and a matching active
 * row exists. Tenant scoping is mandatory for every operation.</p>
 */
@Service
public class HaoyidaCustomerPriceService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    public BigDecimal findEffectivePrice(Long tenantId, Long companyId, Long customerId, Long materialId, String uom) {
        if (tenantId == null || companyId == null || customerId == null || materialId == null || uom == null || uom.trim().isEmpty()) {
            return null;
        }
        List<BigDecimal> rows = jdbcTemplate.query(
                "SELECT price FROM jsh_haoyida_customer_price " +
                        "WHERE tenant_id = ? AND company_id = ? AND customer_id = ? AND material_id = ? AND uom = ? " +
                        "AND enabled = 1 AND valid_from <= CURRENT_DATE " +
                        "AND (valid_to IS NULL OR valid_to >= CURRENT_DATE) ORDER BY id DESC LIMIT 1",
                new Object[]{tenantId, companyId, customerId, materialId, uom.trim()},
                (rs, rowNum) -> rs.getBigDecimal(1));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> getEffectiveInfo(Long tenantId, Long companyId, Long customerId, Long materialId, String uom) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, company_id AS companyId, customer_id AS customerId, material_id AS materialId, uom, price, " +
                        "DATE_FORMAT(valid_from, '%Y-%m-%d') AS validFrom, " +
                        "DATE_FORMAT(valid_to, '%Y-%m-%d') AS validTo, enabled " +
                        "FROM jsh_haoyida_customer_price WHERE tenant_id = ? AND company_id = ? AND customer_id = ? " +
                        "AND material_id = ? AND uom = ? AND enabled = 1 AND valid_from <= CURRENT_DATE " +
                        "AND (valid_to IS NULL OR valid_to >= CURRENT_DATE) ORDER BY id DESC LIMIT 1",
                tenantId, companyId, customerId, materialId, uom.trim());
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> list(Long tenantId, Long companyId, Long customerId, Long materialId) {
        StringBuilder sql = new StringBuilder(
                "SELECT p.id, p.company_id AS companyId, COALESCE(c.company_name,'') AS companyName, " +
                        "p.customer_id AS customerId, p.material_id AS materialId, p.uom, p.price, " +
                        "DATE_FORMAT(p.valid_from, '%Y-%m-%d') AS validFrom, " +
                        "DATE_FORMAT(p.valid_to, '%Y-%m-%d') AS validTo, p.enabled, p.created_by AS createdBy " +
                        "FROM jsh_haoyida_customer_price p " +
                        "LEFT JOIN jsh_haoyida_company c ON c.id=p.company_id AND c.tenant_id=p.tenant_id " +
                        "WHERE p.tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (companyId != null) {
            sql.append(" AND p.company_id = ?");
            args.add(companyId);
        }
        if (customerId != null) {
            sql.append(" AND p.customer_id = ?");
            args.add(customerId);
        }
        if (materialId != null) {
            sql.append(" AND p.material_id = ?");
            args.add(materialId);
        }
        sql.append(" ORDER BY p.id DESC");
        return jdbcTemplate.queryForList(sql.toString(), args.toArray());
    }

    public void save(Long tenantId, Long companyId, Long customerId, Long materialId, String uom, BigDecimal price,
                     LocalDate validFrom, LocalDate validTo, Integer enabled, Long userId) {
        Integer companies = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_haoyida_company WHERE id = ? AND tenant_id = ? AND enabled = 1",
                Integer.class, companyId, tenantId);
        if (companies == null || companies == 0) {
            throw new IllegalArgumentException("公司不存在、已停用或不属于当前租户");
        }
        Integer customers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_supplier WHERE id = ? AND tenant_id = ? AND delete_flag <> '1'",
                Integer.class, customerId, tenantId);
        if (customers == null || customers == 0) {
            throw new IllegalArgumentException("客户不存在或不属于当前租户");
        }
        Integer materials = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM jsh_material WHERE id = ? AND tenant_id = ? AND delete_flag <> '1'",
                Integer.class, materialId, tenantId);
        if (materials == null || materials == 0) {
            throw new IllegalArgumentException("商品不存在或不属于当前租户");
        }
        jdbcTemplate.update(
                "INSERT INTO jsh_haoyida_customer_price " +
                        "(tenant_id, company_id, customer_id, material_id, uom, price, valid_from, valid_to, enabled, created_by) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE price = VALUES(price), valid_from = VALUES(valid_from), " +
                        "valid_to = VALUES(valid_to), enabled = VALUES(enabled), updated_at = CURRENT_TIMESTAMP",
                tenantId, companyId, customerId, materialId, uom.trim(), price,
                Date.valueOf(validFrom), validTo == null ? null : Date.valueOf(validTo), enabled, userId);
    }
}
