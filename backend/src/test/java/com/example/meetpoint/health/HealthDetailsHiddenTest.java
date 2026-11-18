package com.example.meetpoint.health;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 배포 설정(HEALTH_EXPOSE_DETAILS=false, SWAGGER_ENABLED=false)에서 내부 정보가 숨겨지는지 확인한다. */
@SpringBootTest(properties = {"app.health.expose-details=false", "springdoc.api-docs.enabled=false",
        "springdoc.swagger-ui.enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("nodb")
class HealthDetailsHiddenTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void hidesProfilesAndComponentDetails() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEGRADED"))
                .andExpect(jsonPath("$.activeProfiles").isEmpty())
                .andExpect(jsonPath("$.components.database.status").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.components.database.detail").doesNotExist());
    }

    @Test
    void apiDocsDisabled() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
    }
}
