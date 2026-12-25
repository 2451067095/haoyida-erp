package com.jsh.erp.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;

/**
 * Writes a rejection record in its own transaction so it survives the rollback
 * of the sale transaction that the credit check is about to abort.
 */
@Service
public class HaoyidaCreditAuditService {

    @Resource
    private LogService logService;

    @Transactional(value = "transactionManager", rollbackFor = Exception.class,
            propagation = Propagation.REQUIRES_NEW)
    public void logRejected(Long userId, Long tenantId, Long customerId, BigDecimal limit,
                            BigDecimal outstanding, BigDecimal openOrders, BigDecimal increase, BigDecimal over,
                            HttpServletRequest request) throws Exception {
        String content = "拒绝销售出库：客户=" + customerId
                + "，授信=" + limit.stripTrailingZeros().toPlainString()
                + "，当前应收=" + outstanding.stripTrailingZeros().toPlainString()
                + "，未完成订单占用=" + openOrders.stripTrailingZeros().toPlainString()
                + "，本单净新增=" + increase.stripTrailingZeros().toPlainString()
                + "，超过=" + over.stripTrailingZeros().toPlainString();
        logService.insertLogWithUserId(userId, tenantId, "客户信用拦截", content, request);
    }

    @Transactional(value = "transactionManager", rollbackFor = Exception.class,
            propagation = Propagation.REQUIRES_NEW)
    public void logOrderRejected(Long userId, Long tenantId, Long customerId, BigDecimal limit,
                                 BigDecimal outstanding, BigDecimal openOrders, BigDecimal increase,
                                 BigDecimal over, HttpServletRequest request) throws Exception {
        String content = "拒绝销售订单：客户=" + customerId
                + "，授信=" + limit.stripTrailingZeros().toPlainString()
                + "，当前应收=" + outstanding.stripTrailingZeros().toPlainString()
                + "，未完成订单占用=" + openOrders.stripTrailingZeros().toPlainString()
                + "，本单新增=" + increase.stripTrailingZeros().toPlainString()
                + "，超过=" + over.stripTrailingZeros().toPlainString();
        logService.insertLogWithUserId(userId, tenantId, "客户信用拦截", content, request);
    }
}
