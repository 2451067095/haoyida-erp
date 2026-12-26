package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.JSONArray;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.exception.BusinessRunTimeException;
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
import java.util.ArrayList;
import java.util.List;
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

    @GetMapping("/available")
    public Map<String, Object> available(HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        return result(200, "OK", companyService.availableCompanies(user.getTenantId(), request));
    }

    @GetMapping("/members")
    public Map<String, Object> members() throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) {
            return result(403, "仅租户管理员可查看成员公司授权", null);
        }
        return result(200, "OK", companyService.members(user.getTenantId()));
    }

    @PostMapping("/members/save")
    public Map<String, Object> saveMemberCompanies(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) {
            return result(403, "仅租户管理员可维护成员公司授权", null);
        }
        try {
            List<Long> companyIds = new ArrayList<>();
            JSONArray array = body.getJSONArray("companyIds");
            if (array != null) {
                for (int i = 0; i < array.size(); i++) {
                    companyIds.add(array.getLong(i));
                }
            }
            Long targetUserId = body.getLong("userId");
            companyService.saveMemberCompanies(user.getTenantId(), user.getId(), targetUserId, companyIds);
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "公司主档",
                    "保存成员公司授权：用户=" + targetUserId + "，公司=" + companyIds, request);
            return result(200, "OK", companyService.members(user.getTenantId()));
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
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
        try {
            Long companyId = body.getLong("companyId");
            Map<String, Object> selected = companyService.selectCompany(user.getTenantId(), request, companyId);
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "公司主档",
                    "切换当前公司为id=" + companyId + "（会话级，仅影响后续新单据归属）", request);
            return result(200, "OK", selected);
        } catch (BusinessRunTimeException e) {
            return result(e.getCode(), e.getMessage(), null);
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
