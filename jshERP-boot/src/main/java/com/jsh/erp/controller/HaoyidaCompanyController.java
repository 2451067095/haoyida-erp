package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaCompanyService;
import com.jsh.erp.service.LogService;
import com.jsh.erp.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Multi-company master data and current-company session selection.
 * It does not change shared stock calculations.
 */
@RestController
@RequestMapping("/haoyida/company")
public class HaoyidaCompanyController {

    @Resource
    private HaoyidaCompanyService companyService;
    @Resource
    private UserService userService;
    @Resource
    private LogService logService;

    @GetMapping("/list")
    public Map<String, Object> list() throws Exception {
        User user = requireTenantUser();
        return result(200, "OK", companyService.list(user.getTenantId()));
    }

    @GetMapping("/active")
    public Map<String, Object> active(HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        return result(200, "OK", companyService.activeCompanyInfo(user.getTenantId(), request));
    }

    @PostMapping("/save")
    public Map<String, Object> save(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) {
            return result(403, "仅租户管理员可维护公司主档", null);
        }
        try {
            Map<String, Object> saved = companyService.save(user.getTenantId(), user.getId(),
                    body.getLong("id"), body.getString("companyCode"), body.getString("companyName"),
                    body.getString("contact"), body.getString("phone"), body.getString("address"),
                    body.getString("logoPath"), body.getInteger("enabled"), body.getInteger("isDefault"));
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "公司主档",
                    "保存公司主档：" + body.getString("companyCode") + "/" + body.getString("companyName"), request);
            return result(200, "OK", saved);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @PostMapping("/select")
    public Map<String, Object> select(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) {
            return result(403, "仅租户管理员可切换当前公司", null);
        }
        try {
            Long companyId = body.getLong("companyId");
            Map<String, Object> selected = companyService.selectCompany(user.getTenantId(), request, companyId);
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "公司主档",
                    "切换当前公司为id=" + companyId + "（会话级，仅影响后续新单据归属）", request);
            return result(200, "OK", selected);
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
