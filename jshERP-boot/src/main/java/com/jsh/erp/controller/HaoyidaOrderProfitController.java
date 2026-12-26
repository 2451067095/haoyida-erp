package com.jsh.erp.controller;

import com.alibaba.fastjson.JSONObject;
import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaOrderProfitService;
import com.jsh.erp.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HaoyiDa order contribution-profit calculator (read-only v0.1).
 * It accepts direct-fee estimates from the caller and never posts accounting data.
 */
@RestController
@RequestMapping("/haoyida/order-profit")
public class HaoyidaOrderProfitController {

    @Resource
    private HaoyidaOrderProfitService orderProfitService;

    @Resource
    private UserService userService;

    @GetMapping("/sales-out")
    public Map<String, Object> fromSalesOut(@RequestParam("number") String number,
                                            @RequestParam(required = false) BigDecimal deliveryFee,
                                            @RequestParam(required = false) BigDecimal packagingFee,
                                            @RequestParam(required = false) BigDecimal commission,
                                            @RequestParam(required = false) BigDecimal giftCost,
                                            @RequestParam(required = false) BigDecimal otherDirectFee) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            return result(200, "OK", orderProfitService.calculateFromSalesOut(
                    user.getTenantId(), number, deliveryFee, packagingFee, commission, giftCost, otherDirectFee));
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @PostMapping("/calculate")
    public Map<String, Object> calculate(@RequestBody JSONObject body) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            BigDecimal netRevenue = body.getBigDecimal("netSalesAmount");
            BigDecimal productCost = body.getBigDecimal("productCost");
            if (netRevenue == null || productCost == null) {
                return result(400, "netSalesAmount、productCost 不能为空", null);
            }
            return result(200, "OK", orderProfitService.calculate(netRevenue, productCost,
                    body.getBigDecimal("deliveryFee"), body.getBigDecimal("packagingFee"),
                    body.getBigDecimal("commission"), body.getBigDecimal("giftCost"),
                    body.getBigDecimal("otherDirectFee")));
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/by-customer")
    public Map<String, Object> byCustomer(@RequestParam(required = false) String beginDate,
                                          @RequestParam(required = false) String endDate,
                                          @RequestParam(required = false, defaultValue = "false") boolean onlyAudited) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            LocalDate begin = beginDate == null || beginDate.trim().isEmpty() ? null : LocalDate.parse(beginDate.trim());
            LocalDate end = endDate == null || endDate.trim().isEmpty() ? null : LocalDate.parse(endDate.trim());
            return result(200, "OK", orderProfitService.summaryByCustomer(user.getTenantId(), begin, end, onlyAudited));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam(required = false) String beginDate,
                                       @RequestParam(required = false) String endDate,
                                       @RequestParam(required = false) String groupBy,
                                       @RequestParam(required = false, defaultValue = "false") boolean onlyAudited) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            LocalDate begin = beginDate == null || beginDate.trim().isEmpty() ? null : LocalDate.parse(beginDate.trim());
            LocalDate end = endDate == null || endDate.trim().isEmpty() ? null : LocalDate.parse(endDate.trim());
            return result(200, "OK", orderProfitService.summaryByDimension(user.getTenantId(), begin, end, groupBy, onlyAudited));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/by-product")
    public Map<String, Object> byProduct(@RequestParam(required = false) String beginDate,
                                         @RequestParam(required = false) String endDate,
                                         @RequestParam(required = false, defaultValue = "false") boolean onlyAudited) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            LocalDate begin = beginDate == null || beginDate.trim().isEmpty() ? null : LocalDate.parse(beginDate.trim());
            LocalDate end = endDate == null || endDate.trim().isEmpty() ? null : LocalDate.parse(endDate.trim());
            return result(200, "OK", orderProfitService.summaryByProduct(user.getTenantId(), begin, end, onlyAudited));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/by-warehouse")
    public Map<String, Object> byWarehouse(@RequestParam(required = false) String beginDate,
                                           @RequestParam(required = false) String endDate,
                                           @RequestParam(required = false, defaultValue = "false") boolean onlyAudited) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            LocalDate begin = beginDate == null || beginDate.trim().isEmpty() ? null : LocalDate.parse(beginDate.trim());
            LocalDate end = endDate == null || endDate.trim().isEmpty() ? null : LocalDate.parse(endDate.trim());
            return result(200, "OK", orderProfitService.summaryByWarehouse(user.getTenantId(), begin, end, onlyAudited));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
        } catch (IllegalArgumentException e) {
            return result(400, e.getMessage(), null);
        }
    }

    @GetMapping("/by-company")
    public Map<String, Object> byCompany(@RequestParam(required = false) String beginDate,
                                         @RequestParam(required = false) String endDate,
                                         @RequestParam(required = false, defaultValue = "false") boolean onlyAudited) throws Exception {
        User user = requireTenantUser();
        if (!isTenantAdmin(user)) return result(403, "仅租户管理员可查看订单成本与利润", null);
        try {
            LocalDate begin = beginDate == null || beginDate.trim().isEmpty() ? null : LocalDate.parse(beginDate.trim());
            LocalDate end = endDate == null || endDate.trim().isEmpty() ? null : LocalDate.parse(endDate.trim());
            return result(200, "OK", orderProfitService.summaryByCompany(user.getTenantId(), begin, end, onlyAudited));
        } catch (DateTimeParseException e) {
            return result(400, "日期必须为YYYY-MM-DD", null);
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
