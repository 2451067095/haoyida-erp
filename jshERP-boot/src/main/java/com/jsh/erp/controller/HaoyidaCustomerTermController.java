package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaCompanyService;
import com.jsh.erp.service.HaoyidaCustomerTermService;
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
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** HaoyiDa customer credit/term metadata v0.1. Writes are tenant-owner only. */
@RestController
@RequestMapping("/haoyida/customer-term")
public class HaoyidaCustomerTermController {

    @Resource
    private HaoyidaCustomerTermService customerTermService;
    @Resource
    private HaoyidaCompanyService companyService;

    @Resource
    private UserService userService;

    @Resource
    private LogService logService;

    @GetMapping("/get")
    public Map<String, Object> get(@RequestParam Long customerId, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
        return result(200, "OK", customerTermService.get(user.getTenantId(), companyId, customerId));
    }

    @GetMapping("/list")
    public Map<String, Object> list(HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
        return result(200, "OK", customerTermService.list(user.getTenantId(), companyId));
    }

    @GetMapping("/credit-status")
    public Map<String, Object> creditStatus(@RequestParam Long customerId, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
        Map<String, Object> term = customerTermService.get(user.getTenantId(), companyId, customerId);
        BigDecimal outstanding = customerTermService.outstandingReceivable(user.getTenantId(), companyId, customerId);
        BigDecimal openOrderAmount = customerTermService.outstandingSalesOrderAmount(
                user.getTenantId(), companyId, customerId, null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customerId", customerId);
        data.put("companyId", companyId);
        data.put("outstanding", outstanding);
        data.put("openOrderAmount", openOrderAmount);
        List<Map<String, Object>> openOrders = customerTermService.openSalesOrders(
                user.getTenantId(), companyId, customerId);
        data.put("openOrders", openOrders);
        data.put("openOrderCount", openOrders.size());
        if (term == null) {
            data.put("configured", false);
            return result(200, "OK", data);
        }
        BigDecimal creditLimit = (BigDecimal) term.get("creditLimit");
        boolean enabled = Boolean.TRUE.equals(term.get("enabled"));
        data.put("configured", true);
        data.put("enabled", enabled);
        data.put("creditLimit", creditLimit);
        BigDecimal totalExposure = outstanding.add(openOrderAmount);
        data.put("availableCredit", creditLimit.subtract(totalExposure));
        data.put("overLimit", totalExposure.compareTo(creditLimit) > 0);
        return result(200, "OK", data);
    }

    @GetMapping("/due-date")
    public Map<String, Object> dueDate(@RequestParam Long customerId, @RequestParam String billDate,
                                       HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        try {
            LocalDate parsedBillDate = LocalDate.parse(billDate.trim());
            Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            Map<String, Object> term = customerTermService.get(user.getTenantId(), companyId, customerId);
            if (term == null) {
                return result(404, "该客户未配置账期", null);
            }
            Number daysValue = (Number) term.get("graceDays");
            int graceDays = daysValue == null ? 0 : daysValue.intValue();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("customerId", customerId);
            data.put("companyId", companyId);
            data.put("billDate", parsedBillDate.toString());
            data.put("graceDays", graceDays);
            data.put("dueDate", customerTermService.dueDate(parsedBillDate, graceDays).toString());
            return result(200, "OK", data);
        } catch (DateTimeParseException e) {
            return result(400, "billDate 必须为 YYYY-MM-DD", null);
        }
    }

    @PostMapping("/save")
    public Map<String, Object> save(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (user.getId() == null || !user.getId().equals(user.getTenantId())) {
            return result(403, "仅租户管理员可维护客户账期", null);
        }
        Long customerId = body.getLong("customerId");
        BigDecimal creditLimit = body.getBigDecimal("creditLimit");
        Integer graceDays = body.getInteger("graceDays");
        Integer enabled = body.getInteger("enabled");
        if (customerId == null) {
            return result(400, "customerId 不能为空", null);
        }
        if (creditLimit == null || creditLimit.compareTo(BigDecimal.ZERO) < 0) {
            return result(400, "creditLimit 必须大于或等于 0", null);
        }
        if (graceDays == null) {
            graceDays = 0;
        }
        if (graceDays < 0 || graceDays > 365) {
            return result(400, "graceDays 必须在 0 到 365 之间", null);
        }
        if (enabled == null) {
            enabled = 1;
        }
        if (enabled != 0 && enabled != 1) {
            return result(400, "enabled 只能是 0 或 1", null);
        }
        try {
            Long companyId = body.getLong("companyId");
            if (companyId == null) {
                companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            }
            customerTermService.save(user.getTenantId(), companyId, customerId,
                    creditLimit, graceDays, enabled, user.getId());
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "客户信用账期",
                    "保存客户信用账期：公司=" + companyId + "，客户=" + customerId + "，授信="
                            + creditLimit.stripTrailingZeros().toPlainString()
                            + "，账期天数=" + graceDays + "，启用=" + enabled, request);
            return result(200, "OK", customerTermService.get(user.getTenantId(), companyId, customerId));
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

    private Map<String, Object> result(int code, String message, Object data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("msg", message);
        body.put("data", data);
        return body;
    }
}
