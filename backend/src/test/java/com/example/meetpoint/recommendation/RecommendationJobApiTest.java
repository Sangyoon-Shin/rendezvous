package com.example.meetpoint.recommendation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 비동기 추천 API 의 오류 응답 (DB 없는 nodb 프로필). 정상 흐름은 RecommendationJobServiceTest. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("nodb")
class RecommendationJobApiTest {

    private static final String BODY = """
            {"subpurposeCode":"DINING_MEAL","participants":[
              {"nickname":"가","origin":{"label":"집","lat":37.55,"lng":126.97},"maxTravelMinutes":60},
              {"nickname":"나","originStationId":"G0001","maxTravelMinutes":60}]}""";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unknownMethodIsBadRequest() throws Exception {
        mockMvc.perform(post("/api/prototype/recommendation-jobs?method=WRONG")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("method"));
    }

    @Test
    void startWithoutDataFailsImmediatelyInsteadOfCreatingJob() throws Exception {
        mockMvc.perform(post("/api/prototype/recommendation-jobs")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void unknownJobIsNotFoundAndNotCached() throws Exception {
        mockMvc.perform(get("/api/prototype/recommendation-jobs/AAAAAAAAAAAAAAAAAAAAAAAA"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void locationSearchWithoutQueryIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/locations/search"))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("query"));
    }
}
