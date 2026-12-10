package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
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
 * 플레이어를 가리지 않는 전체 변경 이력 검색(GET /api/audit-logs)을, 로그인으로 받은 실제 토큰으로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/audit-search-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class AuditLogSearchApiIntegrationTest
{
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp()
    {
        auditLogRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
        // 시각 순서: 1(op3, 플레이어7, nickname) < 2(op3, 플레이어8, nickname) < 3(op4, 플레이어7, gems, 승인자 4)
        //          < 4(op3, 플레이어7, status) — 같은 날 0시부터 1시간 간격
        log(3, 7, 0, "nickname", null);
        log(3, 8, 1, "nickname", null);
        log(3, 7, 2, "gems", 4L);
        log(4, 7, 3, "status", null);
    }

    private void save(long id, String loginId, OperatorLevel level)
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(id, loginId, passwordEncoder.encode(PASSWORD), level)));
    }

    private void log(long operatorId, long playerId, int hours, String field, Long approvedBy)
    {
        auditLogRepository.save(AuditLogEntity.from(new AuditLogEntry(
                operatorId, playerId, T0.plusSeconds(hours * 3600L), field, "a" + hours, "b" + hours, approvedBy)));
    }

    private String login(String loginId) throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private MockHttpServletRequestBuilder search(String loginId, String query) throws Exception
    {
        return get("/api/audit-logs" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    @Test
    @DisplayName("조건이 없으면 모든 플레이어의 이력이 최근 순으로 나오고, 운영자 로그인 ID가 붙는다")
    void noFilterReturnsEverythingNewestFirst() throws Exception
    {
        mockMvc.perform(search("viewer01", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a3", "a2", "a1", "a0")))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[1].approvedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[3].operatorLoginId").value("operator01"));
    }

    @Test
    @DisplayName("운영자로 거르면 그 운영자가 변경한 이력만 나온다(승인자로는 찾지 않는다)")
    void filterByOperator() throws Exception
    {
        mockMvc.perform(search("viewer01", "?operatorId=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a2", "a1", "a0")));
        // 운영자 4는 승인자로 이력 하나에 있지만, 변경한 이력은 하나뿐이다.
        mockMvc.perform(search("viewer01", "?operatorId=4"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("플레이어와 변경 항목으로 거를 수 있고, 조건을 함께 주면 모두 맞는 이력만 나온다")
    void filterByPlayerAndField() throws Exception
    {
        mockMvc.perform(search("viewer01", "?targetPlayerId=7"))
                .andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(search("viewer01", "?field=nickname"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a1", "a0")));
        mockMvc.perform(search("viewer01", "?targetPlayerId=7&field=nickname&operatorId=3"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].beforeValue").value("a0"));
        // 변경 항목이 비어 있으면 조건을 걸지 않은 것으로 본다.
        mockMvc.perform(search("viewer01", "?field="))
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    @DisplayName("기간은 from 이상, to 미만이라 이어 붙인 기간이 겹치거나 빠지지 않는다")
    void filterByPeriod() throws Exception
    {
        // 1시와 2시 사이: 1시는 포함, 2시는 제외
        mockMvc.perform(search("viewer01", "?from=2026-12-01T01:00:00Z&to=2026-12-01T03:00:00Z"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a2", "a1")));
        mockMvc.perform(search("viewer01", "?from=2026-12-01T02:00:00Z"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a3", "a2")));
        mockMvc.perform(search("viewer01", "?to=2026-12-01T01:00:00Z"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a0")));
    }

    @Test
    @DisplayName("맞는 이력이 없으면 404가 아니라 빈 목록이다(없는 운영자나 플레이어도 마찬가지다)")
    void noMatchIsEmptyPage() throws Exception
    {
        mockMvc.perform(search("viewer01", "?operatorId=999&targetPlayerId=999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    @DisplayName("페이지를 넘겨도 같은 이력이 겹치거나 빠지지 않는다")
    void paging() throws Exception
    {
        mockMvc.perform(search("viewer01", "?size=3&page=0"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a3", "a2", "a1")))
                .andExpect(jsonPath("$.totalElements").value(4));
        mockMvc.perform(search("viewer01", "?size=3&page=1"))
                .andExpect(jsonPath("$.items[*].beforeValue", contains("a0")));
    }

    @Test
    @DisplayName("잘못된 번호, 시각 형식, 기간 순서, 페이지 입력은 400이다")
    void invalidInputIs400() throws Exception
    {
        for (String query : new String[] {
                "?operatorId=0", "?targetPlayerId=-1", "?operatorId=abc", "?from=yesterday", "?to=2026-12-01",
                "?from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z", "?size=101", "?page=-1"})
        {
            mockMvc.perform(search("viewer01", query)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("조회 그룹이 있는 모든 활성 레벨이 읽을 수 있고, 로그인하지 않으면 401이다")
    void accessRules() throws Exception
    {
        for (String loginId : new String[] {"viewer01", "operator01", "supervisor01"})
        {
            assertThat(mockMvc.perform(search(loginId, "")).andReturn().getResponse().getStatus())
                    .as(loginId).isEqualTo(200);
        }
        mockMvc.perform(get("/api/audit-logs")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("읽기 전용이라 POST와 DELETE는 거부된다")
    void readOnly() throws Exception
    {
        String token = login("supervisor01");
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post("/api/audit-logs"), delete("/api/audit-logs")})
        {
            assertThat(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
        assertThat(auditLogRepository.count()).isEqualTo(4);
    }
}
