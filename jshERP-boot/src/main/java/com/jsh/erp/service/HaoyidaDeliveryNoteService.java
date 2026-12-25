package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only, no-price delivery-note data for a sales-out bill. Prices, amounts,
 * discounts, arrears and costs are deliberately not selected or returned.
 */
@Service
public class HaoyidaDeliveryNoteService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    public Map<String, Object> getByNumber(Long tenantId, String number) {
        if (tenantId == null || number == null || number.trim().isEmpty()) {
            throw new IllegalArgumentException("number 不能为空");
        }
        List<Map<String, Object>> heads = jdbcTemplate.queryForList(
                "SELECT h.id, h.number, DATE_FORMAT(h.oper_time,'%Y-%m-%d %H:%i:%s') AS operTime, " +
                        "h.organ_id AS customerId, h.sales_man AS salesMan, h.remark AS headerRemark, " +
                        "h.creator, COALESCE(u.username,'') AS creatorName, s.supplier AS customerName, " +
                        "s.contacts AS customerContact, s.phone_num AS customerPhone, s.telephone AS customerTelephone, " +
                        "s.address AS customerAddress " +
                        "FROM jsh_depot_head h LEFT JOIN jsh_user u ON u.id=h.creator AND u.tenant_id=h.tenant_id " +
                        "LEFT JOIN jsh_supplier s ON s.id=h.organ_id AND s.tenant_id=h.tenant_id " +
                        "WHERE h.tenant_id=? AND h.number=? AND h.type='出库' AND h.sub_type='销售' " +
                        "AND IFNULL(h.delete_flag,'0')<>'1' ORDER BY h.id DESC LIMIT 1",
                tenantId, number.trim());
        if (heads.isEmpty()) {
            throw new IllegalArgumentException("销售出库不存在或不属于当前租户");
        }
        Map<String, Object> h = heads.get(0);
        long headerId = ((Number) h.get("id")).longValue();
        List<Map<String, Object>> companyRows = jdbcTemplate.queryForList(
                "SELECT company_name AS companyName, company_contacts AS companyContacts, " +
                        "company_address AS companyAddress, company_tel AS companyTel, company_fax AS companyFax " +
                        "FROM jsh_system_config WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' ORDER BY id LIMIT 1",
                tenantId);
        Map<String, Object> company = companyRows.isEmpty()
                ? new LinkedHashMap<String, Object>() : new LinkedHashMap<>(companyRows.get(0));

        List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT i.id AS lineId, i.material_id AS materialId, m.name AS materialName, m.standard, " +
                        "m.model, m.color, i.material_unit AS unit, i.oper_number AS quantity, " +
                        "i.basic_number AS basicQuantity, me.bar_code AS barCode, i.sku, i.remark, d.name AS warehouseName " +
                        "FROM jsh_depot_item i " +
                        "LEFT JOIN jsh_material m ON m.id=i.material_id AND m.tenant_id=i.tenant_id " +
                        "LEFT JOIN jsh_material_extend me ON me.id=i.material_extend_id AND me.tenant_id=i.tenant_id " +
                        "LEFT JOIN jsh_depot d ON d.id=i.depot_id AND d.tenant_id=i.tenant_id " +
                        "WHERE i.header_id=? AND i.tenant_id=? AND IFNULL(i.delete_flag,'0')<>'1' ORDER BY i.id",
                headerId, tenantId);

        Map<String, BigDecimal> quantityByUnit = new LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            String unit = item.get("unit") == null ? "" : String.valueOf(item.get("unit"));
            BigDecimal quantity = item.get("quantity") == null ? BigDecimal.ZERO
                    : new BigDecimal(String.valueOf(item.get("quantity")));
            BigDecimal prior = quantityByUnit.get(unit);
            quantityByUnit.put(unit, prior == null ? quantity : prior.add(quantity));
        }

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("customerId", h.get("customerId") == null ? null : ((Number) h.get("customerId")).longValue());
        customer.put("customerName", h.get("customerName"));
        customer.put("contact", h.get("customerContact"));
        customer.put("phone", h.get("customerPhone") != null && !String.valueOf(h.get("customerPhone")).trim().isEmpty()
                ? h.get("customerPhone") : h.get("customerTelephone"));
        customer.put("address", h.get("customerAddress"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("number", h.get("number"));
        result.put("operTime", h.get("operTime"));
        result.put("salesOutId", headerId);
        result.put("company", company);
        result.put("customer", customer);
        result.put("headerRemark", h.get("headerRemark"));
        result.put("salesMan", h.get("salesMan"));
        result.put("creatorName", h.get("creatorName"));
        result.put("items", items);
        result.put("quantityByUnit", quantityByUnit);
        result.put("lineCount", items.size());
        result.put("deliveryNoteType", "销售送货单（无价联）");
        result.put("containsPrice", false);
        result.put("printCopies", 3);
        return result;
    }
}
