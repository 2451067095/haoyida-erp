package com.jsh.erp.controller;

import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaCostPoolService;
import com.jsh.erp.service.LogService;
import com.jsh.erp.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Admin-only maintenance for group-shared moving-average current cost.
 * Shared stock is per material across all warehouses and never split by company.
 */
@RestController
@RequestMapping("/haoyida/cost-pool")
public class HaoyidaCostPoolController {

    @Resource
    private HaoyidaCostPoolService costPoolService;
    @Resource
    private UserService userService;
    @Resource
    private LogService logService;

    @GetMapping("/status")
    public Map<String, Object> status() throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看共享成本池", null);
        return result(200, "OK", costPoolService.status(user.getTenantId()));
    }

    @PostMapping("/recalculate")
    public Map<String, Object> recalculate(HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可重算共享成本池", null);
        Map<String, Object> data = costPoolService.recalculateCurrentUnitPrices(user.getTenantId());
        logService.insertLogWithUserId(user.getId(), user.getTenantId(), "共享成本池",
                "按商品跨仓重算current_unit_price，success=" + data.get("succeeded") + "/" + data.get("materialCount"), request);
        return result(200, "OK", data);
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
