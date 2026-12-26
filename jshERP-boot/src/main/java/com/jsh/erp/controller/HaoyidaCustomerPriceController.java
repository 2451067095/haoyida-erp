package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaCompanyService;
import com.jsh.erp.service.HaoyidaCustomerPriceService;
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
 * HaoyiDa extension: tenant-scoped customer price agreements.
 *
 * <p>This first slice is an API-only core. Price maintenance UI and stricter role
 * permissions are follow-up work; writes are currently restricted to the tenant
 * owner account. Reads are available to every signed-in user of the tenant.</p>
 */
@RestController
@RequestMapping("/haoyida/customer-price")
public class HaoyidaCustomerPriceController {

    @Resource
    private HaoyidaCustomerPriceService customerPriceService;
    @Resource
    private HaoyidaCompanyService companyService;

    @Resource
    private UserService userService;

    @Resource
    private LogService logService;

    @GetMapping("/effective")
    public Map<String, Object> effective(@RequestParam Long customerId, @RequestParam Long materialId,
                                         @RequestParam String uom, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        Long companyId = companyService.resolveCompanyId(user.getTenantId(), request);
        return result(200, "OK", customerPriceService.getEffectiveInfo(
                user.getTenantId(), companyId, customerId, materialId, uom));
    }

    @GetMapping("/list")
    public Map<String, Object> list(@RequestParam(required = false) Long customerId,
                                    @RequestParam(required = false) Long materialId,
                                    @RequestParam(required = false) Long companyId,
                                    HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        Long resolvedCompanyId = companyId != null ? companyId
                : companyService.resolveCompanyId(user.getTenantId(), request);
        return result(200, "OK", customerPriceService.list(
                user.getTenantId(), resolvedCompanyId, customerId, materialId));
    }

    @PostMapping("/save")
    public Map<String, Object> save(@RequestBody JSONObject body, HttpServletRequest request) throws Exception {
        User user = requireTenantUser();
        if (user.getId() == null || !user.getId().equals(user.getTenantId())) {
            return result(403, "仅租户管理员可维护客户价格", null);
        }
        try {
            Long customerId = body.getLong("customerId");
            Long materialId = body.getLong("materialId");
            String uom = body.getString("uom");
            BigDecimal price = body.getBigDecimal("price");
            if (customerId == null || materialId == null || uom == null || uom.trim().isEmpty()) {
                return result(400, "customerId、materialId、uom 不能为空", null);
            }
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                return result(400, "price 必须大于 0", null);
            }

            LocalDate validFrom = parseDate(body.getString("validFrom"));
            if (validFrom == null) {
                validFrom = LocalDate.now();
            }
            LocalDate validTo = parseDate(body.getString("validTo"));
            if (validTo != null && validTo.isBefore(validFrom)) {
                return result(400, "validTo 不能早于 validFrom", null);
            }
            Integer enabled = body.getInteger("enabled");
            if (enabled == null) {
                enabled = 1;
            }
            if (enabled != 0 && enabled != 1) {
                return result(400, "enabled 只能是 0 或 1", null);
            }
            Long companyId = body.getLong("companyId");
            if (companyId == null) {
                companyId = companyService.resolveCompanyId(user.getTenantId(), request);
            }

            customerPriceService.save(user.getTenantId(), companyId, customerId, materialId, uom, price,
                    validFrom, validTo, enabled, user.getId());
            logService.insertLogWithUserId(user.getId(), user.getTenantId(), "客户专属价",
                    "保存客户专属价：公司=" + companyId + "，客户=" + customerId + "，商品=" + materialId + "，单位=" + uom
                            + "，价格=" + price.stripTrailingZeros().toPlainString()
                            + "，有效期=" + validFrom + "~" + (validTo == null ? "不限" : validTo)
                            + "，启用=" + enabled, request);
            return result(200, "OK", customerPriceService.getEffectiveInfo(
                    user.getTenantId(), companyId, customerId, materialId, uom));
        } catch (DateTimeParseException | IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return LocalDate.parse(value.trim());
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
