package com.jsh.erp.service;

import com.jsh.erp.datasource.vo.DepotHeadVo4StatementAccount;
import com.jsh.erp.constants.BusinessConstants;
import com.jsh.erp.exception.BusinessRunTimeException;
import com.jsh.erp.utils.Tools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * HaoyiDa extension: customer credit limit and payment-term metadata (v0.1).
 *
 * <p>Stores/reads the terms, expands a bill date, and checks sale-out debt
 * plus unfulfilled sales-order commitments against the limit.</p>
 */
@Service
public class HaoyidaCustomerTermService {

    private static final Logger logger = LoggerFactory.getLogger(HaoyidaCustomerTermService.class);

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Resource
    @Lazy
    private DepotHeadService depotHeadService;

    @Resource
    private HaoyidaCreditAuditService creditAuditService;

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

    /**
     * Outstanding customer receivable based on the native statement-account query.
     * This is the same view used by the "待收款客户" dialog, not supplier/info.allNeedPay.
     */
    public BigDecimal outstandingReceivable(Long customerId) throws Exception {
        // The controller layer normally derives allNeed after loading the rows. We
        // must apply the very same formula here; the raw mapper value is null.
        String beginTime = Tools.parseDayToTime("1990-01-01", BusinessConstants.DAY_FIRST_TIME);
        String endTime = Tools.parseDayToTime(LocalDate.now().toString(), BusinessConstants.DAY_LAST_TIME);
        String[] organArray = depotHeadService.getOrganArray("销售", "");
        List<DepotHeadVo4StatementAccount> rows = depotHeadService.getStatementAccount(
                beginTime, endTime, customerId.intValue(), organArray, 1,
                "客户", "出库", "销售", "入库", "销售退货", "收款", 0, 1000);
        BigDecimal total = BigDecimal.ZERO;
        if (rows != null) {
            for (DepotHeadVo4StatementAccount row : rows) {
                if (customerId.equals(row.getId())) {
                    BigDecimal preNeed = row.getBeginNeed().add(row.getPreDebtMoney())
                            .subtract(row.getPreReturnDebtMoney()).subtract(row.getPreBackMoney());
                    BigDecimal realDebtMoney = row.getDebtMoney().subtract(row.getReturnDebtMoney());
                    total = total.add(preNeed.add(realDebtMoney).subtract(row.getBackMoney()));
                }
            }
        }
        return total;
    }

    /**
     * First credit-control slice: check a newly created sale-out against the
     * customer's enabled credit limit. Terms absent / disabled are not restricted.
     * A configured limit of zero permits no credit sale.
     */
    public void checkCreditForSale(Long tenantId, Long customerId, BigDecimal additionalDebt,
                                   String linkedOrderNumber, Long userId,
                                   HttpServletRequest request) throws Exception {
        if (tenantId == null || customerId == null || additionalDebt == null
                || additionalDebt.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        Map<String, Object> term = get(tenantId, customerId);
        if (term == null || !Boolean.TRUE.equals(term.get("enabled"))) {
            return;
        }
        BigDecimal limit = (BigDecimal) term.get("creditLimit");
        if (limit == null) {
            return;
        }
        // Serialize new credit increases for this customer until the surrounding sale
        // transaction commits/rolls back. add/update use READ_COMMITTED so the next
        // waiter sees the committed balance instead of a pre-lock snapshot.
        jdbcTemplate.queryForList(
                "SELECT id FROM jsh_supplier WHERE id = ? AND tenant_id = ? FOR UPDATE",
                Long.class, customerId, tenantId);
        BigDecimal outstanding = outstandingReceivable(customerId);
        BigDecimal openOrders = outstandingSalesOrderAmount(tenantId, customerId, null);
        // Shipping against an unfinished sales order replaces part of that commitment;
        // it must not be counted both as open-order exposure and as new receivable.
        BigDecimal released = BigDecimal.ZERO;
        if (linkedOrderNumber != null && !linkedOrderNumber.isEmpty()) {
            released = remainingSalesOrderAmount(tenantId, customerId, linkedOrderNumber).min(additionalDebt);
        }
        BigDecimal committed = outstanding.add(openOrders);
        BigDecimal after = committed.add(additionalDebt).subtract(released);
        if (after.compareTo(limit) > 0) {
            BigDecimal netIncrease = after.subtract(committed);
            try {
                creditAuditService.logRejected(userId, tenantId, customerId, limit, outstanding,
                        openOrders, netIncrease, after.subtract(limit), request);
            } catch (Exception auditException) {
                logger.warn("HaoyiDa credit rejection audit log failed", auditException);
            }
            String message = "客户信用额度不足（含未完成订单占用）：授信 "
                    + limit.stripTrailingZeros().toPlainString()
                    + "，当前应收 " + outstanding.stripTrailingZeros().toPlainString()
                    + "，未完成订单占用 " + openOrders.stripTrailingZeros().toPlainString()
                    + "，本单净新增 " + netIncrease.stripTrailingZeros().toPlainString()
                    + "，超过 " + after.subtract(limit).stripTrailingZeros().toPlainString();
            throw new BusinessRunTimeException(50991, message);
        }
    }

    /**
     * Sum the still-unbilled value of sales orders that are drafts, audited or
     * partially fulfilled. Completed orders (status 2) are excluded; linked
     * non-deleted sale-outs reduce their order's outstanding commitment.
     * This is a header-amount reservation, not a tax/discount-precise line allocation.
     */
    public BigDecimal outstandingSalesOrderAmount(Long tenantId, Long customerId, String excludeOrderNumber) {
        String sql = "SELECT COALESCE(SUM(GREATEST(o.discount_last_money - COALESCE((" +
                "SELECT SUM(so.discount_last_money) FROM jsh_depot_head so " +
                "WHERE so.tenant_id=o.tenant_id AND so.link_number=o.number " +
                "AND so.type='出库' AND so.sub_type='销售' AND IFNULL(so.delete_flag,'0')<>'1'" +
                "),0),0)),0) " +
                "FROM jsh_depot_head o WHERE o.tenant_id=? AND o.organ_id=? " +
                "AND o.type='其它' AND o.sub_type='销售订单' AND IFNULL(o.delete_flag,'0')<>'1' " +
                "AND o.status IN ('0','1','3')";
        BigDecimal result;
        if (excludeOrderNumber != null && !excludeOrderNumber.isEmpty()) {
            result = jdbcTemplate.queryForObject(sql + " AND o.number <> ?", BigDecimal.class,
                    tenantId, customerId, excludeOrderNumber);
        } else {
            result = jdbcTemplate.queryForObject(sql, BigDecimal.class, tenantId, customerId);
        }
        return result == null ? BigDecimal.ZERO : result;
    }

    /**
     * Read-only breakdown of the same unfulfilled sales-order commitments
     * included in outstandingSalesOrderAmount. Helps explain the credit status;
     * it does not reserve stock or post any accounting data.
     */
    public List<Map<String, Object>> openSalesOrders(Long tenantId, Long customerId) {
        String sql = "SELECT x.* FROM (" +
                "SELECT o.id, o.number, o.status, " +
                "CASE o.status WHEN '0' THEN '草稿' WHEN '1' THEN '已审核' WHEN '3' THEN '部分履约' ELSE o.status END AS statusLabel, " +
                "DATE_FORMAT(o.oper_time,'%Y-%m-%d %H:%i:%s') AS operTime, " +
                "o.discount_last_money AS orderAmount, " +
                "COALESCE((SELECT SUM(so.discount_last_money) FROM jsh_depot_head so " +
                "WHERE so.tenant_id=o.tenant_id AND so.link_number=o.number " +
                "AND so.type='出库' AND so.sub_type='销售' AND IFNULL(so.delete_flag,'0')<>'1'),0) AS fulfilledAmount, " +
                "GREATEST(o.discount_last_money - COALESCE((SELECT SUM(so.discount_last_money) FROM jsh_depot_head so " +
                "WHERE so.tenant_id=o.tenant_id AND so.link_number=o.number AND so.type='出库' AND so.sub_type='销售' " +
                "AND IFNULL(so.delete_flag,'0')<>'1'),0),0) AS remainingAmount " +
                "FROM jsh_depot_head o WHERE o.tenant_id=? AND o.organ_id=? " +
                "AND o.type='其它' AND o.sub_type='销售订单' AND IFNULL(o.delete_flag,'0')<>'1' " +
                "AND o.status IN ('0','1','3')) x WHERE x.remainingAmount>0 ORDER BY x.operTime, x.id";
        return jdbcTemplate.queryForList(sql, tenantId, customerId);
    }

    /**
     * Remaining commitment of one specific unfinished sales order, including
     * subtraction of linked non-deleted sale-outs.
     */
    public BigDecimal remainingSalesOrderAmount(Long tenantId, Long customerId, String orderNumber) {
        String sql = "SELECT GREATEST(o.discount_last_money - COALESCE((" +
                "SELECT SUM(so.discount_last_money) FROM jsh_depot_head so " +
                "WHERE so.tenant_id=o.tenant_id AND so.link_number=o.number " +
                "AND so.type='出库' AND so.sub_type='销售' AND IFNULL(so.delete_flag,'0')<>'1'" +
                "),0),0) FROM jsh_depot_head o " +
                "WHERE o.tenant_id=? AND o.organ_id=? AND o.number=? " +
                "AND o.type='其它' AND o.sub_type='销售订单' AND IFNULL(o.delete_flag,'0')<>'1' " +
                "AND o.status IN ('0','1','3')";
        List<BigDecimal> rows = jdbcTemplate.queryForList(sql, BigDecimal.class,
                tenantId, customerId, orderNumber);
        return rows.isEmpty() || rows.get(0) == null ? BigDecimal.ZERO : rows.get(0);
    }

    /**
     * Order-stage reservation. A newly saved/edited sales order must fit
     * outstanding receivables + other open order commitments + this order.
     * The current order number is excluded on edit so its old value is not double-counted.
     */
    public void checkCreditForSalesOrder(Long tenantId, Long customerId, String excludeOrderNumber,
                                         BigDecimal additionalAmount, Long userId,
                                         HttpServletRequest request) throws Exception {
        if (tenantId == null || customerId == null || additionalAmount == null
                || additionalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }
        Map<String, Object> term = get(tenantId, customerId);
        if (term == null || !Boolean.TRUE.equals(term.get("enabled"))) {
            return;
        }
        BigDecimal limit = (BigDecimal) term.get("creditLimit");
        if (limit == null) {
            return;
        }
        jdbcTemplate.queryForList(
                "SELECT id FROM jsh_supplier WHERE id = ? AND tenant_id = ? FOR UPDATE",
                Long.class, customerId, tenantId);
        BigDecimal outstanding = outstandingReceivable(customerId);
        BigDecimal openOrders = outstandingSalesOrderAmount(tenantId, customerId, excludeOrderNumber);
        BigDecimal committed = outstanding.add(openOrders);
        BigDecimal after = committed.add(additionalAmount);
        if (after.compareTo(limit) > 0) {
            try {
                creditAuditService.logOrderRejected(userId, tenantId, customerId, limit,
                        outstanding, openOrders, additionalAmount, after.subtract(limit), request);
            } catch (Exception auditException) {
                logger.warn("HaoyiDa sales-order credit rejection audit log failed", auditException);
            }
            String message = "客户信用额度不足（含未完成订单占用）：授信 "
                    + limit.stripTrailingZeros().toPlainString()
                    + "，当前应收 " + outstanding.stripTrailingZeros().toPlainString()
                    + "，未完成订单占用 " + openOrders.stripTrailingZeros().toPlainString()
                    + "，本单新增 " + additionalAmount.stripTrailingZeros().toPlainString()
                    + "，超过 " + after.subtract(limit).stripTrailingZeros().toPlainString();
            throw new BusinessRunTimeException(50991, message);
        }
    }
}
