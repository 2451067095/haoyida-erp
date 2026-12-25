package com.jsh.erp.controller;

import org.junit.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class HaoyidaHealthControllerTest {

    @Test
    public void healthReportsOnlyLiveness() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new HaoyidaHealthController()).build();
        mvc.perform(get("/haoyida/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("haoyida-erp"))
                .andExpect(jsonPath("$.platform").value("jshERP"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }
}
