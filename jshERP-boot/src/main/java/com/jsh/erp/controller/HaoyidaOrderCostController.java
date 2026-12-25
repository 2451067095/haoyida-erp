package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaOrderCostService;
import com.jsh.erp.service.LogService;
import com.jsh.erp.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Manual direct-cost records used by the read-only order contribution-profit v0.1.
 * Writes are restricted to the tenant owner, consistent with the other HaoyiDa
 * configuration APIs. No voucher or cost-accounting posts are made here.
 */
@RestController
@RequestMapping("/haoyida/order-cost")
public class HaoyidaOrderCostController {

    @Resource
    private HaoyidaOrderCostService orderCostService;

    @Resource
    private UserService userService;

    @Resource
    private LogService logService;

    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam("salesOutNumber") String salesOutNumber) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单直接费用", null);
        try {
            return result(200, "OK", orderCostService.listBySalesOutNumber(user.getTenantId(), salesOutNumber));
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @PostMapping("/save")
    public Map<String, Object> save(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (user.getId() == null || !user.getId().equals(user.getTenantId())) {
            return result(403, "仅租户管理员可维护订单直接费用", null);
        }
        try {
            String number = body.getString("salesOutNumber");
            String costType = body.getString("costType");
            BigDecimal amount = body.getBigDecimal("amount");
            Integer enabled = body.getInteger("enabled");
            Map<String, Object> saved = orderCostService.save(user.getTenantId(), user.getId(), number,
                    costType, amount, body.getString("remark"), enabled);
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "订单直接费用",
                    "保存订单直接费用：销售出库=" + number + "，类型=" + costType + "，金额="
                            + (amount == null ? "" : amount.stripTrailingZeros().toPlainString())
                            + "，启用=" + (enabled == null ? 1 : enabled), request);
            return result(200, "OK", saved);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    private User requireTenantUser() throws Exception {
        User user = userService.getCurrentUser();
        if (user == null || user.getTenantId() == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        return user;
    }

    private boolean isTenantAdmin(User user) {
        return user.getId() != null && user.getId().equals(user.getTenantId());
    }

    private Map<String, Object> result(int code, String message, Object data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("msg", message);
        body.put("data", data);
        return body;
    }
}
