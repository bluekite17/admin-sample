package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.permission.ApiGroup;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * API 그룹별 접근 제어(403)를 로그인으로 받은 실제 토큰으로 확인한다.
 *
 * <p>이 테스트는 "접근 제어를 통과했는가"만 본다. 통과한 뒤의 응답(수정 결과 등)은 각 API의 테스트에서 확인한다.
 * 통과하면 본문이 없어 400이 나오거나 대상이 없어 404가 나올 수 있으므로, 수정 API는 403도 401도 아니라는
 * 점으로 확인한다. 변경 이력 조회의 실제 응답은 AuditLogApiIntegrationTest가 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/access-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class ApiGroupAccessIntegrationTest
{

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void saveOperators()
    {
        operatorRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
    }

    private void save(long id, String loginId, OperatorLevel level)
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(id, loginId, passwordEncoder.encode(PASSWORD), level)));
    }

    private String loginAndGetToken(String loginId) throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private int statusOf(MockHttpServletRequestBuilder request, String loginId) throws Exception
    {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + loginAndGetToken(loginId)))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("수정 그룹이 없는 VIEWER가 수정 API를 부르면 403과 필요한 그룹을 응답한다")
    void viewerCannotUpdate() throws Exception
    {
        mockMvc.perform(put("/api/players/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginAndGetToken("viewer01"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"hero\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.detail").value("Access denied"))
                .andExpect(jsonPath("$.requiredGroup").value("PLAYER_UPDATE"));
    }

    @Test
    @DisplayName("403 응답은 필요한 그룹만 알리고 레벨이나 다른 그룹 같은 정책 내용은 알리지 않는다")
    void forbiddenBodyDoesNotRevealPolicy() throws Exception
    {
        String body = mockMvc.perform(put("/api/players/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginAndGetToken("viewer01"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("VIEWER").doesNotContain("OPERATOR").doesNotContain("SUPERVISOR");
        for (ApiGroup group : ApiGroup.values())
        {
            if (group != ApiGroup.PLAYER_UPDATE)
            {
                assertThat(body).as(group.name()).doesNotContain(group.name());
            }
        }
    }

    @Test
    @DisplayName("수정 그룹이 있는 OPERATOR와 SUPERVISOR는 접근 제어를 통과한다")
    void operatorAndSupervisorPassUpdateRule() throws Exception
    {
        for (String loginId : new String[] {"operator01", "supervisor01"})
        {
            // 본문 없이 보내므로 컨트롤러에서 400이 나온다. 403과 401이 아니면 접근 제어를 통과한 것이다.
            assertThat(statusOf(put("/api/players/1"), loginId)).as(loginId).isNotIn(401, 403);
        }
    }

    @Test
    @DisplayName("조회 그룹은 모든 활성 레벨이 쓸 수 있다")
    void everyActiveLevelCanRead() throws Exception
    {
        for (String loginId : new String[] {"viewer01", "operator01", "supervisor01"})
        {
            assertThat(statusOf(get("/api/players"), loginId)).as(loginId).isEqualTo(200);
            assertThat(statusOf(get("/api/players/1"), loginId)).as(loginId).isEqualTo(404);
            // 없는 플레이어의 이력이라 404이다. 403이 아니라는 것이 접근 제어를 통과했다는 뜻이다.
            assertThat(statusOf(get("/api/players/1/audit-logs"), loginId)).as(loginId).isEqualTo(404);
        }
    }

    @Test
    @DisplayName("로그인하지 않은 요청은 그룹 규칙이 있는 경로도 403이 아니라 401이다")
    void unauthenticatedGets401() throws Exception
    {
        mockMvc.perform(put("/api/players/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/players")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/players")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("규칙에 없는 /api 경로와 메서드는 SUPERVISOR도 403으로 거부하고 그룹은 알리지 않는다")
    void unmappedApiIsDeniedForEveryone() throws Exception
    {
        String token = loginAndGetToken("supervisor01");
        MockHttpServletRequestBuilder[] requests = {
                get("/api/unknown"),
                post("/api/players"),
                delete("/api/players/1"),
                get("/api/players/1/extra"),
                put("/api/players")
        };
        for (MockHttpServletRequestBuilder request : requests)
        {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                    .andExpect(jsonPath("$.requiredGroup").doesNotExist());
        }
    }

    @Test
    @DisplayName("경로 끝에 /를 붙여 규칙을 피할 수 없다")
    void trailingSlashDoesNotBypass() throws Exception
    {
        // 끝에 /가 붙은 수정 경로는 어떤 그룹 규칙에도 맞지 않아 기본 거부(403)로 떨어진다.
        // 수정 그룹이 있는 SUPERVISOR도 막히므로, 규칙을 피해 컨트롤러까지 가는 길은 없다.
        for (String loginId : new String[] {"viewer01", "supervisor01"})
        {
            mockMvc.perform(put("/api/players/1/")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginAndGetToken(loginId)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        mockMvc.perform(put("/api/players/1/")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("로그인한 뒤에 레벨이 내려가면 다음 요청부터 새 레벨로 판단한다")
    void demotionIsReflected() throws Exception
    {
        String token = loginAndGetToken("operator01");
        assertThat(mockMvc.perform(put("/api/players/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus()).isNotIn(401, 403);

        save(3, "operator01", OperatorLevel.VIEWER);

        mockMvc.perform(put("/api/players/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("PLAYER_UPDATE"));
    }

    @Test
    @DisplayName("/api/me는 어느 레벨이든 로그인했으면 쓸 수 있다")
    void meIsOpenToEveryLoggedInOperator() throws Exception
    {
        for (String loginId : new String[] {"viewer01", "operator01", "supervisor01"})
        {
            assertThat(statusOf(get("/api/me"), loginId)).as(loginId).isEqualTo(200);
        }
    }
}
