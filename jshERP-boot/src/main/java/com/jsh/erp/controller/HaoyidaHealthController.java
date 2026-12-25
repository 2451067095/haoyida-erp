package com.jsh.erp.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HaoyiDa deployment liveness probe.
 *
 * <p>This deliberately reports only process liveness and does not touch business data,
 * sessions or external services. Readiness still has to be checked through the normal
 * authenticated application flow (MySQL/Redis/login).</p>
 */
@RestController
@RequestMapping("/haoyida")
public class HaoyidaHealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "haoyida-erp");
        body.put("platform", "jshERP");
        body.put("timestamp", Instant.now().toString());
        return body;
    }
}
