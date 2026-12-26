package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only order contribution-profit calculator, v0.1.
 *
 * Revenue is the native after-discount amount (discount_last_money), product
 * cost is native purchase_unit_price * basic_number. Delivery/packaging/
 * commission/gift/other direct fees are caller-supplied because native fields
 * do not classify those costs consistently. This is contribution profit only,
 * never final company net profit.
 */
@Service
public class HaoyidaOrderProfitService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Resource
    private HaoyidaOrderCostService orderCostService;

    public Map<String, Object> calculateFromSalesOut(Long tenantId, String number,
                                                     BigDecimal deliveryFee, BigDecimal packagingFee,
                                                     BigDecimal commission, BigDecimal giftCost,
                                                     BigDecimal otherDirectFee) {
        if (tenantId == null || number == null || number.trim().isEmpty()) {
            throw new IllegalArgumentException("number 不能为空");
        }
        List<Map<String, Object>> headers = jdbcTemplate.queryForList(
                "SELECT id, number, organ_id AS customerId, discount_last_money, other_money, discount_money, total_price " +
                        "FROM jsh_depot_head WHERE tenant_id=? AND number=? AND type='出库' AND sub_type='销售' " +
                        "AND IFNULL(delete_flag,'0')<>'1' ORDER BY id DESC LIMIT 1",
                tenantId, number.trim());
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("销售出库不存在或不属于当前租户");
        }
        Map<String, Object> h = headers.get(0);
        long headerId = ((Number) h.get("id")).longValue();
        BigDecimal netRevenue = decimal(h.get("discount_last_money"));
        Map<String, Object> costRow = jdbcTemplate.queryForMap(
                "SELECT COALESCE(SUM(purchase_unit_price * basic_number),0) AS productCost, " +
                        "COALESCE(SUM(tax_money),0) AS taxAmount, COALESCE(SUM(basic_number),0) AS totalBasicQuantity, " +
                        "COALESCE(SUM(CASE WHEN basic_number>0 AND (purchase_unit_price IS NULL OR purchase_unit_price<=0) " +
                        "THEN 1 ELSE 0 END),0) AS missingCostLines " +
                        "FROM jsh_depot_item WHERE header_id=? AND tenant_id=? AND IFNULL(delete_flag,'0')<>'1'",
                headerId, tenantId);
        Map<String, BigDecimal> storedCosts = orderCostService.enabledAmountsByType(tenantId, headerId);
        BigDecimal storedDelivery = storedCosts.get("delivery");
        BigDecimal storedPackaging = storedCosts.get("packaging");
        BigDecimal storedCommission = storedCosts.get("commission");
        BigDecimal storedGift = storedCosts.get("gift");
        BigDecimal storedOther = storedCosts.get("other");
        Map<String, Object> result = calculate(netRevenue, decimal(costRow.get("productCost")),
                nonNegative("配送费用", deliveryFee).add(storedDelivery),
                nonNegative("包装费用", packagingFee).add(storedPackaging),
                nonNegative("业务员提成", commission).add(storedCommission),
                nonNegative("赠品成本", giftCost).add(storedGift),
                nonNegative("其他直接费用", otherDirectFee).add(storedOther));
        result.put("salesOutId", headerId);
        result.put("number", h.get("number"));
        result.put("customerId", h.get("customerId") == null ? null : ((Number) h.get("customerId")).longValue());
        BigDecimal taxAmount = decimal(costRow.get("taxAmount"));
        BigDecimal missingCostLines = decimal(costRow.get("missingCostLines"));
        List<String> warnings = new ArrayList<>();
        if (taxAmount.signum() > 0) {
            warnings.add("存在税额；v0.1未做税务口径确认，仅按discount_last_money展示净收入及taxAmount");
        }
        if (missingCostLines.signum() > 0) {
            warnings.add("有" + missingCostLines.stripTrailingZeros().toPlainString()
                    + "行采购单价缺失或为0，商品毛利可能高估");
        }
        result.put("taxAmount", taxAmount);
        result.put("totalBasicQuantity", decimal(costRow.get("totalBasicQuantity")));
        result.put("missingCostLines", missingCostLines);
        result.put("warnings", warnings);
        result.put("nativeOtherMoneyNotAutoDeducted", decimal(h.get("other_money")));
        result.put("nativeDiscountMoneyNotDoubleDeducted", decimal(h.get("discount_money")));
        result.put("storedCosts", storedCosts);
        result.put("storedDirectFees", storedDelivery.add(storedPackaging).add(storedCommission)
                .add(storedGift).add(storedOther));
        return result;
    }

    public Map<String, Object> calculate(BigDecimal netRevenue, BigDecimal productCost,
                                         BigDecimal deliveryFee, BigDecimal packagingFee,
                                         BigDecimal commission, BigDecimal giftCost,
                                         BigDecimal otherDirectFee) {
        netRevenue = nonNegative("销售净收入", netRevenue);
        productCost = nonNegative("商品销售成本", productCost);
        deliveryFee = nonNegative("配送费用", deliveryFee);
        packagingFee = nonNegative("包装费用", packagingFee);
        commission = nonNegative("业务员提成", commission);
        giftCost = nonNegative("赠品成本", giftCost);
        otherDirectFee = nonNegative("其他直接费用", otherDirectFee);

        BigDecimal grossProfit = netRevenue.subtract(productCost);
        BigDecimal totalDirectFees = deliveryFee.add(packagingFee).add(commission)
                .add(giftCost).add(otherDirectFee);
        BigDecimal contribution = grossProfit.subtract(totalDirectFees);
        BigDecimal margin = netRevenue.signum() == 0 ? null
                : grossProfit.multiply(new BigDecimal("100")).divide(netRevenue, 2, RoundingMode.HALF_UP);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("netSalesAmount", netRevenue);
        result.put("productCost", productCost);
        result.put("productGrossProfit", grossProfit);
        result.put("grossMarginPercent", margin);
        result.put("deliveryFee", deliveryFee);
        result.put("packagingFee", packagingFee);
        result.put("commission", commission);
        result.put("giftCost", giftCost);
        result.put("otherDirectFee", otherDirectFee);
        result.put("totalDirectFees", totalDirectFees);
        result.put("contributionProfit", contribution);
        result.put("finalNetProfit", false);
        result.put("profitScope", "订单贡献利润（非企业最终净利润）");
        result.put("formulaVersion", "v0.1");
        return result;
    }

    /**
     * Read-only contribution-profit overview by customer for non-deleted sales-out
     * bills in an optional inclusive date range. Native sale-out lines provide
     * revenue and purchase_unit_price * basic_number cost; persisted enabled
     * order-cost rows provide direct fees. This is not a final net-profit report.
     */
    public Map<String, Object> summaryByCustomer(Long tenantId, LocalDate beginDate, LocalDate endDate) {
        return summaryByCustomer(tenantId, beginDate, endDate, false);
    }

    public Map<String, Object> summaryByCustomer(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                 boolean onlyAudited) {
        if (tenantId == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        String auditFilter = onlyAudited ? " AND h.status='1'" : "";
        String sql = "SELECT h.organ_id AS customerId, s.supplier AS customerName, " +
                "COUNT(DISTINCT h.id) AS salesOutCount, " +
                "COALESCE(SUM(h.discount_last_money),0) AS netSalesAmount, " +
                "COALESCE(SUM(x.cost),0) AS productCost, " +
                "COALESCE(SUM(x.tax),0) AS taxAmount, " +
                "COALESCE(SUM(x.missing),0) AS missingCostLines, " +
                "COALESCE(SUM(f.fees),0) AS storedDirectFees " +
                "FROM jsh_depot_head h " +
                "JOIN (SELECT header_id, " +
                "SUM(COALESCE(purchase_unit_price,0)*basic_number) cost, SUM(COALESCE(tax_money,0)) tax, " +
                "SUM(CASE WHEN basic_number>0 AND (purchase_unit_price IS NULL OR purchase_unit_price<=0) THEN 1 ELSE 0 END) missing " +
                "FROM jsh_depot_item WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' GROUP BY header_id) x ON x.header_id=h.id " +
                "LEFT JOIN (SELECT sales_out_id, SUM(CASE WHEN enabled=1 THEN amount ELSE 0 END) fees " +
                "FROM jsh_haoyida_order_cost WHERE tenant_id=? GROUP BY sales_out_id) f ON f.sales_out_id=h.id " +
                "LEFT JOIN jsh_supplier s ON s.id=h.organ_id AND s.tenant_id=h.tenant_id " +
                "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                "AND h.oper_time>=? AND h.oper_time<?" + auditFilter + " GROUP BY h.organ_id, s.supplier ORDER BY h.organ_id";
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, tenantId, tenantId, tenantId,
                Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalFees = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        long totalCount = 0;
        long totalMissing = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal net = decimal(r.get("netSalesAmount"));
            BigDecimal cost = decimal(r.get("productCost"));
            BigDecimal fees = decimal(r.get("storedDirectFees"));
            BigDecimal gross = net.subtract(cost);
            BigDecimal contribution = gross.subtract(fees);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("customerId", ((Number) r.get("customerId")).longValue());
            row.put("customerName", r.get("customerName"));
            row.put("salesOutCount", ((Number) r.get("salesOutCount")).longValue());
            row.put("netSalesAmount", net);
            row.put("productCost", cost);
            row.put("productGrossProfit", gross);
            row.put("grossMarginPercent", net.signum() == 0 ? null
                    : gross.multiply(new BigDecimal("100")).divide(net, 2, RoundingMode.HALF_UP));
            row.put("storedDirectFees", fees);
            row.put("contributionProfit", contribution);
            row.put("taxAmount", decimal(r.get("taxAmount")));
            long missing = ((Number) r.get("missingCostLines")).longValue();
            row.put("missingCostLines", missing);
            row.put("costDataMissing", missing > 0);
            rows.add(row);
            totalNet = totalNet.add(net);
            totalCost = totalCost.add(cost);
            totalFees = totalFees.add(fees);
            totalTax = totalTax.add(decimal(r.get("taxAmount")));
            totalCount += ((Number) r.get("salesOutCount")).longValue();
            totalMissing += missing;
        }
        BigDecimal totalGross = totalNet.subtract(totalCost);
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("salesOutCount", totalCount);
        totals.put("netSalesAmount", totalNet);
        totals.put("productCost", totalCost);
        totals.put("productGrossProfit", totalGross);
        totals.put("grossMarginPercent", totalNet.signum() == 0 ? null
                : totalGross.multiply(new BigDecimal("100")).divide(totalNet, 2, RoundingMode.HALF_UP));
        totals.put("storedDirectFees", totalFees);
        totals.put("contributionProfit", totalGross.subtract(totalFees));
        totals.put("taxAmount", totalTax);
        totals.put("missingCostLines", totalMissing);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("groupBy", "customer");
        result.put("onlyAudited", onlyAudited);
        result.put("statusScope", onlyAudited ? "audited-only(status=1)" : "all-including-drafts");
        result.put("rows", rows);
        result.put("totals", totals);
        result.put("finalNetProfit", false);
        result.put("profitScope", "按客户的订单贡献利润汇总（非企业最终净利润）");
        result.put("note", onlyAudited
                ? "仅已审核销售出库(status=1)按日期范围汇总；直接费只含已启用持久化费用"
                : "所有未删除销售出库（含草稿）按日期范围汇总；直接费只含已启用持久化费用，未传/未存的手工费用不计");
        return result;
    }

    /**
     * Same read-only contribution-profit summary grouped by customer, salesman
     * or calendar month. The grouping expression is selected from a fixed
     * whitelist; it is never built from caller text.
     */
    public Map<String, Object> summaryByDimension(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                  String requestedGroupBy) {
        return summaryByDimension(tenantId, beginDate, endDate, requestedGroupBy, false);
    }

    public Map<String, Object> summaryByDimension(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                  String requestedGroupBy, boolean onlyAudited) {
        String groupBy = requestedGroupBy == null || requestedGroupBy.trim().isEmpty()
                ? "customer" : requestedGroupBy.trim();
        if ("customer".equals(groupBy)) {
            Map<String, Object> result = summaryByCustomer(tenantId, beginDate, endDate, onlyAudited);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
            for (Map<String, Object> row : rows) {
                row.put("groupKey", row.get("customerId"));
                row.put("groupName", row.get("customerName"));
            }
            return result;
        }
        if ("company".equals(groupBy)) {
            Map<String, Object> result = summaryByCompany(tenantId, beginDate, endDate, onlyAudited);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("rows");
            for (Map<String, Object> row : rows) {
                row.put("groupKey", row.get("companyId"));
                row.put("groupName", row.get("companyName"));
            }
            return result;
        }
        if (tenantId == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        String auditFilter = onlyAudited ? " AND h.status='1'" : "";
        String keyExpr;
        String scope;
        if ("salesman".equals(groupBy)) {
            keyExpr = "COALESCE(NULLIF(TRIM(h.sales_man),''),'未指定')";
            scope = "业务员";
        } else if ("month".equals(groupBy)) {
            keyExpr = "DATE_FORMAT(h.oper_time,'%Y-%m')";
            scope = "月份";
        } else {
            throw new IllegalArgumentException("groupBy 只能是 customer/salesman/month/company");
        }
        String sql = "SELECT " + keyExpr + " AS groupKey, " + keyExpr + " AS groupName, " +
                "COUNT(DISTINCT h.id) AS salesOutCount, " +
                "COALESCE(SUM(h.discount_last_money),0) AS netSalesAmount, " +
                "COALESCE(SUM(x.cost),0) AS productCost, " +
                "COALESCE(SUM(x.tax),0) AS taxAmount, " +
                "COALESCE(SUM(x.missing),0) AS missingCostLines, " +
                "COALESCE(SUM(f.fees),0) AS storedDirectFees " +
                "FROM jsh_depot_head h " +
                "JOIN (SELECT header_id, " +
                "SUM(COALESCE(purchase_unit_price,0)*basic_number) cost, SUM(COALESCE(tax_money,0)) tax, " +
                "SUM(CASE WHEN basic_number>0 AND (purchase_unit_price IS NULL OR purchase_unit_price<=0) THEN 1 ELSE 0 END) missing " +
                "FROM jsh_depot_item WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' GROUP BY header_id) x ON x.header_id=h.id " +
                "LEFT JOIN (SELECT sales_out_id, SUM(CASE WHEN enabled=1 THEN amount ELSE 0 END) fees " +
                "FROM jsh_haoyida_order_cost WHERE tenant_id=? GROUP BY sales_out_id) f ON f.sales_out_id=h.id " +
                "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                "AND h.oper_time>=? AND h.oper_time<?" + auditFilter + " GROUP BY " + keyExpr + " ORDER BY groupKey";
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, tenantId, tenantId, tenantId,
                Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalFees = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        long totalCount = 0;
        long totalMissing = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal net = decimal(r.get("netSalesAmount"));
            BigDecimal cost = decimal(r.get("productCost"));
            BigDecimal fees = decimal(r.get("storedDirectFees"));
            BigDecimal gross = net.subtract(cost);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("groupKey", r.get("groupKey"));
            row.put("groupName", r.get("groupName"));
            row.put("salesOutCount", ((Number) r.get("salesOutCount")).longValue());
            row.put("netSalesAmount", net);
            row.put("productCost", cost);
            row.put("productGrossProfit", gross);
            row.put("grossMarginPercent", net.signum() == 0 ? null
                    : gross.multiply(new BigDecimal("100")).divide(net, 2, RoundingMode.HALF_UP));
            row.put("storedDirectFees", fees);
            row.put("contributionProfit", gross.subtract(fees));
            row.put("taxAmount", decimal(r.get("taxAmount")));
            long missing = ((Number) r.get("missingCostLines")).longValue();
            row.put("missingCostLines", missing);
            row.put("costDataMissing", missing > 0);
            rows.add(row);
            totalNet = totalNet.add(net);
            totalCost = totalCost.add(cost);
            totalFees = totalFees.add(fees);
            totalTax = totalTax.add(decimal(r.get("taxAmount")));
            totalCount += ((Number) r.get("salesOutCount")).longValue();
            totalMissing += missing;
        }
        BigDecimal totalGross = totalNet.subtract(totalCost);
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("salesOutCount", totalCount);
        totals.put("netSalesAmount", totalNet);
        totals.put("productCost", totalCost);
        totals.put("productGrossProfit", totalGross);
        totals.put("grossMarginPercent", totalNet.signum() == 0 ? null
                : totalGross.multiply(new BigDecimal("100")).divide(totalNet, 2, RoundingMode.HALF_UP));
        totals.put("storedDirectFees", totalFees);
        totals.put("contributionProfit", totalGross.subtract(totalFees));
        totals.put("taxAmount", totalTax);
        totals.put("missingCostLines", totalMissing);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("groupBy", groupBy);
        result.put("onlyAudited", onlyAudited);
        result.put("statusScope", onlyAudited ? "audited-only(status=1)" : "all-including-drafts");
        result.put("rows", rows);
        result.put("totals", totals);
        result.put("finalNetProfit", false);
        result.put("profitScope", "按" + scope + "的订单贡献利润汇总（非企业最终净利润）");
        result.put("note", onlyAudited
                ? "仅已审核销售出库(status=1)按日期范围汇总；直接费只含已启用持久化费用"
                : "所有未删除销售出库（含草稿）按日期范围汇总；直接费只含已启用持久化费用");
        return result;
    }

    /**
     * Read-only product-level sales contribution summary for non-deleted sale-outs.
     * Revenue uses line all_price; order-level header discounts and stored direct
     * fees are not allocated to products and are surfaced as warnings/reconciliation.
     */
    public Map<String, Object> summaryByProduct(Long tenantId, LocalDate beginDate, LocalDate endDate) {
        return summaryByProduct(tenantId, beginDate, endDate, false);
    }

    public Map<String, Object> summaryByProduct(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                boolean onlyAudited) {
        if (tenantId == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        String auditFilter = onlyAudited ? " AND h.status='1'" : "";
        String sql = "SELECT i.material_id AS materialId, m.name AS materialName, " +
                "COUNT(DISTINCT h.id) AS salesOutCount, " +
                "COALESCE(SUM(i.basic_number),0) AS totalBasicQuantity, " +
                "COALESCE(SUM(i.all_price),0) AS netSalesAmount, " +
                "COALESCE(SUM(COALESCE(i.purchase_unit_price,0)*i.basic_number),0) AS productCost, " +
                "COALESCE(SUM(i.tax_money),0) AS taxAmount, " +
                "COALESCE(SUM(CASE WHEN i.basic_number>0 AND (i.purchase_unit_price IS NULL OR i.purchase_unit_price<=0) THEN 1 ELSE 0 END),0) AS missingCostLines " +
                "FROM jsh_depot_head h JOIN jsh_depot_item i ON i.header_id=h.id AND i.tenant_id=h.tenant_id AND IFNULL(i.delete_flag,'0')<>'1' " +
                "LEFT JOIN jsh_material m ON m.id=i.material_id AND m.tenant_id=i.tenant_id " +
                "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                "AND h.oper_time>=? AND h.oper_time<?" + auditFilter + " GROUP BY i.material_id, m.name ORDER BY SUM(i.all_price) DESC";
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, tenantId,
                Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        long totalMissing = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal net = decimal(r.get("netSalesAmount"));
            BigDecimal cost = decimal(r.get("productCost"));
            BigDecimal gross = net.subtract(cost);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("materialId", ((Number) r.get("materialId")).longValue());
            row.put("materialName", r.get("materialName"));
            row.put("salesOutCount", ((Number) r.get("salesOutCount")).longValue());
            row.put("totalBasicQuantity", decimal(r.get("totalBasicQuantity")));
            row.put("netSalesAmount", net);
            row.put("productCost", cost);
            row.put("productGrossProfit", gross);
            row.put("grossMarginPercent", net.signum() == 0 ? null
                    : gross.multiply(new BigDecimal("100")).divide(net, 2, RoundingMode.HALF_UP));
            row.put("taxAmount", decimal(r.get("taxAmount")));
            long missing = ((Number) r.get("missingCostLines")).longValue();
            row.put("missingCostLines", missing);
            row.put("costDataMissing", missing > 0);
            rows.add(row);
            totalNet = totalNet.add(net);
            totalCost = totalCost.add(cost);
            totalTax = totalTax.add(decimal(r.get("taxAmount")));
            totalMissing += missing;
        }
        BigDecimal headerNet = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(h.discount_last_money),0) FROM jsh_depot_head h " +
                        "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                        "AND h.oper_time>=? AND h.oper_time<?" + auditFilter,
                BigDecimal.class, tenantId, Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        if (headerNet == null) {
            headerNet = BigDecimal.ZERO;
        }
        Long distinctSalesOutCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT h.id) FROM jsh_depot_head h JOIN jsh_depot_item i " +
                        "ON i.header_id=h.id AND i.tenant_id=h.tenant_id AND IFNULL(i.delete_flag,'0')<>'1' " +
                        "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                        "AND h.oper_time>=? AND h.oper_time<?" + auditFilter,
                Long.class, tenantId, Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        BigDecimal totalGross = totalNet.subtract(totalCost);
        BigDecimal unallocated = headerNet.subtract(totalNet);
        List<String> warnings = new ArrayList<>();
        if (unallocated.signum() != 0) {
            warnings.add("明细all_price合计与表头discount_last_money不一致（差额 "
                    + unallocated.stripTrailingZeros().toPlainString()
                    + "）；v0.1未分摊表头级优惠，商品维度收入可能不等于表头口径");
        }
        warnings.add("订单直接费用为订单级记录，未分摊到商品；本接口只到商品毛利，不含直接费用");
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("salesOutCount", distinctSalesOutCount == null ? 0L : distinctSalesOutCount);
        totals.put("netSalesAmount", totalNet);
        totals.put("productCost", totalCost);
        totals.put("productGrossProfit", totalGross);
        totals.put("grossMarginPercent", totalNet.signum() == 0 ? null
                : totalGross.multiply(new BigDecimal("100")).divide(totalNet, 2, RoundingMode.HALF_UP));
        totals.put("taxAmount", totalTax);
        totals.put("missingCostLines", totalMissing);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("groupBy", "product");
        result.put("onlyAudited", onlyAudited);
        result.put("statusScope", onlyAudited ? "audited-only(status=1)" : "all-including-drafts");
        result.put("rows", rows);
        result.put("totals", totals);
        result.put("headerNetSalesAmount", headerNet);
        result.put("unallocatedHeaderDiscount", unallocated);
        result.put("warnings", warnings);
        result.put("finalNetProfit", false);
        result.put("profitScope", "按商品的商品毛利汇总（不含订单级直接费用，非企业最终净利润）");
        return result;
    }

    /**
     * Read-only warehouse-level gross-profit summary, using line all_price and
     * purchase cost. Order-level direct fees and header discounts are not
     * allocated to warehouses; warnings/reconciliation are returned explicitly.
     */
    public Map<String, Object> summaryByWarehouse(Long tenantId, LocalDate beginDate, LocalDate endDate) {
        return summaryByWarehouse(tenantId, beginDate, endDate, false);
    }

    public Map<String, Object> summaryByWarehouse(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                  boolean onlyAudited) {
        if (tenantId == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        String auditFilter = onlyAudited ? " AND h.status='1'" : "";
        String sql = "SELECT i.depot_id AS warehouseId, d.name AS warehouseName, " +
                "COUNT(DISTINCT h.id) AS salesOutCount, " +
                "COALESCE(SUM(i.basic_number),0) AS totalBasicQuantity, " +
                "COALESCE(SUM(i.all_price),0) AS netSalesAmount, " +
                "COALESCE(SUM(COALESCE(i.purchase_unit_price,0)*i.basic_number),0) AS productCost, " +
                "COALESCE(SUM(i.tax_money),0) AS taxAmount, " +
                "COALESCE(SUM(CASE WHEN i.basic_number>0 AND (i.purchase_unit_price IS NULL OR i.purchase_unit_price<=0) THEN 1 ELSE 0 END),0) AS missingCostLines " +
                "FROM jsh_depot_head h JOIN jsh_depot_item i ON i.header_id=h.id AND i.tenant_id=h.tenant_id AND IFNULL(i.delete_flag,'0')<>'1' " +
                "LEFT JOIN jsh_depot d ON d.id=i.depot_id AND d.tenant_id=i.tenant_id " +
                "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                "AND h.oper_time>=? AND h.oper_time<?" + auditFilter + " GROUP BY i.depot_id, d.name ORDER BY SUM(i.all_price) DESC";
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, tenantId,
                Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        long totalMissing = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal net = decimal(r.get("netSalesAmount"));
            BigDecimal cost = decimal(r.get("productCost"));
            BigDecimal gross = net.subtract(cost);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("warehouseId", r.get("warehouseId") == null ? null : ((Number) r.get("warehouseId")).longValue());
            row.put("warehouseName", r.get("warehouseName"));
            row.put("salesOutCount", ((Number) r.get("salesOutCount")).longValue());
            row.put("totalBasicQuantity", decimal(r.get("totalBasicQuantity")));
            row.put("netSalesAmount", net);
            row.put("productCost", cost);
            row.put("productGrossProfit", gross);
            row.put("grossMarginPercent", net.signum() == 0 ? null
                    : gross.multiply(new BigDecimal("100")).divide(net, 2, RoundingMode.HALF_UP));
            row.put("taxAmount", decimal(r.get("taxAmount")));
            long missing = ((Number) r.get("missingCostLines")).longValue();
            row.put("missingCostLines", missing);
            row.put("costDataMissing", missing > 0);
            rows.add(row);
            totalNet = totalNet.add(net);
            totalCost = totalCost.add(cost);
            totalTax = totalTax.add(decimal(r.get("taxAmount")));
            totalMissing += missing;
        }
        BigDecimal headerNet = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(h.discount_last_money),0) FROM jsh_depot_head h " +
                        "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                        "AND h.oper_time>=? AND h.oper_time<?" + auditFilter,
                BigDecimal.class, tenantId, Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        if (headerNet == null) {
            headerNet = BigDecimal.ZERO;
        }
        Long distinctSalesOutCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT h.id) FROM jsh_depot_head h JOIN jsh_depot_item i " +
                        "ON i.header_id=h.id AND i.tenant_id=h.tenant_id AND IFNULL(i.delete_flag,'0')<>'1' " +
                        "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                        "AND h.oper_time>=? AND h.oper_time<?" + auditFilter,
                Long.class, tenantId, Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        BigDecimal totalGross = totalNet.subtract(totalCost);
        BigDecimal unallocated = headerNet.subtract(totalNet);
        List<String> warnings = new ArrayList<>();
        if (unallocated.signum() != 0) {
            warnings.add("明细all_price合计与表头discount_last_money不一致（差额 "
                    + unallocated.stripTrailingZeros().toPlainString()
                    + "）；v0.1未分摊表头级优惠，仓库维度收入可能不等于表头口径");
        }
        warnings.add("订单直接费用为订单级记录，未分摊到仓库；本接口只到仓库商品毛利，不含直接费用");
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("salesOutCount", distinctSalesOutCount == null ? 0L : distinctSalesOutCount);
        totals.put("netSalesAmount", totalNet);
        totals.put("productCost", totalCost);
        totals.put("productGrossProfit", totalGross);
        totals.put("grossMarginPercent", totalNet.signum() == 0 ? null
                : totalGross.multiply(new BigDecimal("100")).divide(totalNet, 2, RoundingMode.HALF_UP));
        totals.put("taxAmount", totalTax);
        totals.put("missingCostLines", totalMissing);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("groupBy", "warehouse");
        result.put("onlyAudited", onlyAudited);
        result.put("statusScope", onlyAudited ? "audited-only(status=1)" : "all-including-drafts");
        result.put("rows", rows);
        result.put("totals", totals);
        result.put("headerNetSalesAmount", headerNet);
        result.put("unallocatedHeaderDiscount", unallocated);
        result.put("warnings", warnings);
        result.put("finalNetProfit", false);
        result.put("profitScope", "按仓库的商品毛利汇总（不含订单级直接费用，非企业最终净利润）");
        return result;
    }

    /**
     * Read-only contribution-profit summary attributed by document header company_id.
     * The shared stock cost pool is not split by company; this is a management view
     * of company-attributed revenue and costs, not a company-level balance sheet.
     */
    public Map<String, Object> summaryByCompany(Long tenantId, LocalDate beginDate, LocalDate endDate,
                                                boolean onlyAudited) {
        if (tenantId == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        LocalDate begin = beginDate == null ? LocalDate.of(1990, 1, 1) : beginDate;
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        if (end.isBefore(begin)) {
            throw new IllegalArgumentException("endDate 不能早于 beginDate");
        }
        String auditFilter = onlyAudited ? " AND h.status='1'" : "";
        String sql = "SELECT h.company_id AS companyId, COALESCE(c.company_name,'未归属公司') AS companyName, " +
                "COUNT(DISTINCT h.id) AS salesOutCount, " +
                "COALESCE(SUM(h.discount_last_money),0) AS netSalesAmount, " +
                "COALESCE(SUM(x.cost),0) AS productCost, " +
                "COALESCE(SUM(x.tax),0) AS taxAmount, " +
                "COALESCE(SUM(x.missing),0) AS missingCostLines, " +
                "COALESCE(SUM(f.fees),0) AS storedDirectFees " +
                "FROM jsh_depot_head h " +
                "JOIN (SELECT header_id, " +
                "SUM(COALESCE(purchase_unit_price,0)*basic_number) cost, SUM(COALESCE(tax_money,0)) tax, " +
                "SUM(CASE WHEN basic_number>0 AND (purchase_unit_price IS NULL OR purchase_unit_price<=0) THEN 1 ELSE 0 END) missing " +
                "FROM jsh_depot_item WHERE tenant_id=? AND IFNULL(delete_flag,'0')<>'1' GROUP BY header_id) x ON x.header_id=h.id " +
                "LEFT JOIN (SELECT sales_out_id, SUM(CASE WHEN enabled=1 THEN amount ELSE 0 END) fees " +
                "FROM jsh_haoyida_order_cost WHERE tenant_id=? GROUP BY sales_out_id) f ON f.sales_out_id=h.id " +
                "LEFT JOIN jsh_haoyida_company c ON c.id=h.company_id AND c.tenant_id=h.tenant_id " +
                "WHERE h.tenant_id=? AND h.type='出库' AND h.sub_type='销售' AND IFNULL(h.delete_flag,'0')<>'1' " +
                "AND h.oper_time>=? AND h.oper_time<?" + auditFilter + " GROUP BY h.company_id, c.company_name ORDER BY h.company_id";
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, tenantId, tenantId, tenantId,
                Date.valueOf(begin), Date.valueOf(end.plusDays(1)));
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalNet = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalFees = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        long totalCount = 0;
        long totalMissing = 0;
        for (Map<String, Object> r : raw) {
            BigDecimal net = decimal(r.get("netSalesAmount"));
            BigDecimal cost = decimal(r.get("productCost"));
            BigDecimal fees = decimal(r.get("storedDirectFees"));
            BigDecimal gross = net.subtract(cost);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("companyId", r.get("companyId") == null ? null : ((Number) r.get("companyId")).longValue());
            row.put("companyName", r.get("companyName"));
            row.put("salesOutCount", ((Number) r.get("salesOutCount")).longValue());
            row.put("netSalesAmount", net);
            row.put("productCost", cost);
            row.put("productGrossProfit", gross);
            row.put("grossMarginPercent", net.signum() == 0 ? null
                    : gross.multiply(new BigDecimal("100")).divide(net, 2, RoundingMode.HALF_UP));
            row.put("storedDirectFees", fees);
            row.put("contributionProfit", gross.subtract(fees));
            row.put("taxAmount", decimal(r.get("taxAmount")));
            long missing = ((Number) r.get("missingCostLines")).longValue();
            row.put("missingCostLines", missing);
            row.put("costDataMissing", missing > 0);
            rows.add(row);
            totalNet = totalNet.add(net);
            totalCost = totalCost.add(cost);
            totalFees = totalFees.add(fees);
            totalTax = totalTax.add(decimal(r.get("taxAmount")));
            totalCount += ((Number) r.get("salesOutCount")).longValue();
            totalMissing += missing;
        }
        // Company operating expenses are company-scoped (migration013). They are
        // subtracted only in this company overview, not in per-order contribution.
        Map<Long, BigDecimal> opexByCompany = new HashMap<>();
        List<Map<String, Object>> opexRows = jdbcTemplate.queryForList(
                "SELECT company_id AS companyId, COALESCE(SUM(amount),0) AS operatingExpense " +
                        "FROM jsh_haoyida_operating_expense WHERE tenant_id=? AND enabled=1 " +
                        "AND expense_date>=? AND expense_date<=? GROUP BY company_id",
                tenantId, Date.valueOf(begin), Date.valueOf(end));
        for (Map<String, Object> r : opexRows) {
            if (r.get("companyId") != null) {
                opexByCompany.put(((Number) r.get("companyId")).longValue(), decimal(r.get("operatingExpense")));
            }
        }
        Set<Long> seenCompanies = new HashSet<>();
        for (Map<String, Object> row : rows) {
            Object cidObj = row.get("companyId");
            if (cidObj instanceof Number) seenCompanies.add(((Number) cidObj).longValue());
        }
        List<Map<String, Object>> enabledCompanies = jdbcTemplate.queryForList(
                "SELECT id AS companyId, company_name AS companyName " +
                        "FROM jsh_haoyida_company WHERE tenant_id=? AND enabled=1 ORDER BY id", tenantId);
        for (Map<String, Object> c : enabledCompanies) {
            Long cid = ((Number) c.get("companyId")).longValue();
            if (seenCompanies.add(cid)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("companyId", cid);
                row.put("companyName", c.get("companyName"));
                row.put("salesOutCount", 0L);
                row.put("netSalesAmount", BigDecimal.ZERO);
                row.put("productCost", BigDecimal.ZERO);
                row.put("productGrossProfit", BigDecimal.ZERO);
                row.put("grossMarginPercent", null);
                row.put("storedDirectFees", BigDecimal.ZERO);
                row.put("contributionProfit", BigDecimal.ZERO);
                row.put("taxAmount", BigDecimal.ZERO);
                row.put("missingCostLines", 0L);
                row.put("costDataMissing", false);
                rows.add(row);
            }
        }
        rows.sort((a, b) -> {
            Long x = a.get("companyId") instanceof Number ? ((Number) a.get("companyId")).longValue() : Long.MAX_VALUE;
            Long y = b.get("companyId") instanceof Number ? ((Number) b.get("companyId")).longValue() : Long.MAX_VALUE;
            return x.compareTo(y);
        });
        BigDecimal totalOperatingExpense = BigDecimal.ZERO;
        for (Map<String, Object> row : rows) {
            Long cid = row.get("companyId") instanceof Number ? ((Number) row.get("companyId")).longValue() : null;
            BigDecimal operatingExpense = cid == null ? BigDecimal.ZERO : opexByCompany.getOrDefault(cid, BigDecimal.ZERO);
            BigDecimal contribution = (BigDecimal) row.get("contributionProfit");
            row.put("operatingExpense", operatingExpense);
            row.put("managementResultAfterOperatingExpense", contribution.subtract(operatingExpense));
            totalOperatingExpense = totalOperatingExpense.add(operatingExpense);
        }
        BigDecimal totalGross = totalNet.subtract(totalCost);
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("salesOutCount", totalCount);
        totals.put("netSalesAmount", totalNet);
        totals.put("productCost", totalCost);
        totals.put("productGrossProfit", totalGross);
        totals.put("grossMarginPercent", totalNet.signum() == 0 ? null
                : totalGross.multiply(new BigDecimal("100")).divide(totalNet, 2, RoundingMode.HALF_UP));
        totals.put("storedDirectFees", totalFees);
        totals.put("contributionProfit", totalGross.subtract(totalFees));
        totals.put("taxAmount", totalTax);
        totals.put("missingCostLines", totalMissing);
        totals.put("operatingExpense", totalOperatingExpense);
        totals.put("managementResultAfterOperatingExpense",
                totalGross.subtract(totalFees).subtract(totalOperatingExpense));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("beginDate", begin.toString());
        result.put("endDate", end.toString());
        result.put("groupBy", "company");
        result.put("onlyAudited", onlyAudited);
        result.put("statusScope", onlyAudited ? "audited-only(status=1)" : "all-including-drafts");
        result.put("rows", rows);
        result.put("totals", totals);
        result.put("finalNetProfit", false);
        result.put("profitScope", "按单据所属公司的订单贡献利润，扣除公司期间费用后的管理结果（非正式公司净利润）");
        result.put("operatingExpenseIncluded", true);
        result.put("note", "公司归属取jsh_depot_head.company_id；期间费用为公司范围已启用记录；库存及成本池仍为集团共享，不拆分库存资产；未验证正式税额/退货口径");
        return result;
    }

    private BigDecimal nonNegative(String label, BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(label + "必须大于或等于0");
        }
        return value;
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
