package com.enoca.flowpilot.controller;

import com.enoca.flowpilot.repository.EmployeeRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "JWT_SECRET=MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=")
@AutoConfigureMockMvc
class NotificationIntegrationTest {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired EmployeeRepository employees;

    private RequestPostProcessor user(String name) {
        Long id = employees.findByEmail(name + "@company.com").orElseThrow().getId();
        return jwt().jwt(token -> token.claim("employeeId", id));
    }

    private long id(String response, String path) {
        return JsonPath.<Number>read(response, path).longValue();
    }

    @Test
    void authenticationRequired() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/notifications/stream")).andExpect(status().isUnauthorized());
    }

    @Test
    void routesOnlyToActiveApproversAndIsolatesReadState() throws Exception {
        var owner = user("boran.employee");
        var manager = user("gokhan.manager");
        var hr = user("ayse.hr");
        String inbox = "/api/notifications";
        String draft = mvc.perform(post("/api/requests").with(owner).contentType("application/json")
                .content("""
                        {"requestType":"LEAVE","priority":"MEDIUM","details":{"totalDays":"4"}}
                        """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String request = "/api/requests/" + id(draft, "$.id");
        mvc.perform(get(inbox).with(manager)).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(post(request + "/submit").with(owner)).andExpect(status().isOk());
        mvc.perform(get(inbox).with(hr)).andExpect(jsonPath("$.unread").value(0));
        String first = mvc.perform(get(inbox).with(manager))
                .andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        String mark = inbox + "/" + id(first, "$.items[0].id") + "/read";
        mvc.perform(post(mark).with(hr)).andExpect(status().isNotFound());
        mvc.perform(post(mark).with(manager)).andExpect(status().isNoContent());
        mvc.perform(get(inbox).with(manager)).andExpect(jsonPath("$.unread").value(0));

        String pending = mvc.perform(get("/api/approvals/pending").with(manager))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/approvals/" + id(pending, "$[0].stepId") + "/approve")
                .with(manager).contentType("application/json").content("{}")).andExpect(status().isOk());
        mvc.perform(get(inbox).with(owner)).andExpect(jsonPath("$.items[0].kind").value("PROGRESS"));
        mvc.perform(get(inbox).with(hr)).andExpect(jsonPath("$.items[0].kind").value("PENDING"));
        mvc.perform(post(request + "/cancel").with(owner)).andExpect(status().isOk());
        mvc.perform(get(inbox).with(hr)).andExpect(jsonPath("$.items[0].kind").value("CANCELLED"))
                .andExpect(jsonPath("$.unread").value(2));
        mvc.perform(post(inbox + "/read-all").with(hr)).andExpect(status().isNoContent());
        mvc.perform(get(inbox).with(hr)).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(get(inbox).with(owner)).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(get(inbox).with(manager)).andExpect(jsonPath("$.unread").value(0));
    }
}
