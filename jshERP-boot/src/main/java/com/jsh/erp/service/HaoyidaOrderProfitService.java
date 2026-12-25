package com.jsh.erp.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
