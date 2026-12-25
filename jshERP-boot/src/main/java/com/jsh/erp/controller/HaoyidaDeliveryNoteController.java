package com.jsh.erp.controller;

import com.jsh.erp.datasource.entities.User;
import com.jsh.erp.service.HaoyidaDeliveryNoteService;
import com.jsh.erp.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Read-only no-price delivery note data for browser print/preview.
 * The public HTML page renders the data; the data endpoint itself requires login.
 */
@RestController
@RequestMapping("/haoyida/delivery-note")
public class HaoyidaDeliveryNoteController {

    @Resource
    private HaoyidaDeliveryNoteService deliveryNoteService;

    @Resource
    private UserService userService;

    @GetMapping("/data")
    public Map<String, Object> data(@RequestParam("number") String number) throws Exception {
        User user = userService.getCurrentUser();
        if (user == null || user.getTenantId() == null) {
            throw new IllegalArgumentException("仅租户账号可用");
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("code", 200);
            body.put("msg", "OK");
            body.put("data", deliveryNoteService.getByNumber(user.getTenantId(), number));
            return body;
        } catch (IllegalArgumentException e) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("code", 400);
            body.put("msg", e.getMessage());
            body.put("data", null);
            return body;
        }
    }
}
