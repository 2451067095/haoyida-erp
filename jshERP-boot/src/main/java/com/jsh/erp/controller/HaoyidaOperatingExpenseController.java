package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaCompanyService;
import com.jsh.erp.service.HaoyidaOperatingExpenseService;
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
import java.util.Map;

/**
 * HaoyiDa company-period operating-expense registration (manual v0.1).
 */
@RestController
@RequestMapping("/haoyida/operating-expense")
public class HaoyidaOperatingExpenseController {

    @Resource
    private HaoyidaOperatingExpenseService expenseService;
    @Resource
    private HaoyidaCompanyService companyService;

    @Resource
    private UserService userService;

    @Resource
    private LogService logService;

    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam(required = false) String beginDate,
                                    @RequestParam(required = false) String endDate,
                                    HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看企业经营费用", null);
        try {
            Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            return result(200, "OK", expenseService.list(user.getTenantId(), companyId,
                    parseDate(beginDate), parseDate(endDate)));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam(required = false) String beginDate,
                                       @RequestParam(required = false) String endDate,
                                       HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看企业经营费用", null);
        try {
            Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            return result(200, "OK", expenseService.summary(user.getTenantId(), companyId,
                    parseDate(beginDate), parseDate(endDate)));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @PostMapping("/save")
    public Map<String, Object> save(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (user.getId() == null || !user.getId().equals(user.getTenantId())) {
            return result(403, "仅租户管理员可登记企业经营费用", null);
        }
        try {
            String dateText = body.getString("expenseDate");
            if (dateText == null) {
                throw new IllegalArgumentException("expenseDate 不能为空");
            }
            LocalDate expenseDate = LocalDate.parse(dateText.trim());
            BigDecimal amount = body.getBigDecimal("amount");
            String category = body.getString("category");
            Long companyId = body.getLong("companyId");
            if (companyId == null) {
                companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            }
            Map<String, Object> saved = expenseService.save(user.getTenantId(), companyId, user.getId(),
                    expenseDate, category, amount, body.getString("remark"));
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "企业经营费用",
                    "登记企业经营费用：公司=" + companyId + "，日期=" + expenseDate + "，类别=" + category + "，金额="
                            + (amount == null ? "" : amount.stripTrailingZeros().toPlainString()), request);
            return result(200, "OK", saved);
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    private LocalDate parseDate(String value) {
        return value == null || value.trim().isEmpty() ? null : LocalDate.parse(value.trim());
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
