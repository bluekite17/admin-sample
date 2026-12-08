package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.ApprovalRequestRepository;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 승인 흐름 전체를 로그인으로 받은 실제 토큰으로 처음부터 끝까지 따라가는 시나리오 테스트와,
 * 승인 API 여섯 개의 레벨별 접근 권한 표 검사. 개별 동작은 ApprovalApiIntegrationTest가 이미 확인하므로
 * 여기서는 여러 API를 이어 썼을 때 결과가 맞물리는지를 본다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/approval-flow-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class ApprovalFlowIntegrationTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private ApprovalRequestRepository approvalRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp()
    {
        approvalRepository.deleteAllInBatch();
        auditLogRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
        playerRepository.save(PlayerEntity.from(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 500, CREATED, CREATED)));
    }

    private void save(long id, String loginId, OperatorLevel level)
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(id, loginId, passwordEncoder.encode(PASSWORD), level)));
    }

    private String login(String loginId) throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private MockHttpServletRequestBuilder as(String loginId, MockHttpServletRequestBuilder builder) throws Exception
    {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    private long request(String loginId, String body) throws Exception
    {
        String response = mockMvc.perform(as(loginId, post("/api/approvals")
                        .contentType(MediaType.APPLICATION_JSON).content(body)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private void decide(String loginId, long id, String action, int expectedStatus) throws Exception
    {
        mockMvc.perform(as(loginId, post("/api/approvals/" + id + "/" + action)))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("요청, 거절, 취소, 승인을 이어서 쓰면 플레이어, 요청 목록, 변경 이력이 서로 맞는다")
    void wholeFlow() throws Exception
    {
        // OPERATOR가 재화 증감 두 건과 상태 변경 한 건을 요청한다. 승인 전에는 아무것도 바뀌지 않는다.
        long spend = request("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-200}");
        long bonus = request("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":50}");
        long lock = request("operator01", "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"LOCKED\"}");
        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(500);
        mockMvc.perform(as("viewer01", get("/api/players/7/audit-logs")))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(as("operator01", get("/api/approvals?status=PENDING")))
                .andExpect(jsonPath("$.totalElements").value(3));

        // 하나는 거절, 하나는 요청자가 취소, 나머지 둘은 승인한다.
        decide("supervisor01", bonus, "reject", 200);
        decide("operator01", lock, "cancel", 200);
        decide("supervisor01", spend, "approve", 200);
        // 거절된 것, 취소된 것, 승인된 것은 더 처리할 수 없다.
        decide("supervisor01", bonus, "approve", 409);
        decide("supervisor01", lock, "approve", 409);
        decide("supervisor01", spend, "reject", 409);
        decide("operator01", spend, "cancel", 409);

        // 승인된 한 건만 플레이어에 반영된다.
        var player = playerRepository.findById(7L).orElseThrow().toDomain();
        assertThat(player.gems()).isEqualTo(300);
        assertThat(player.status()).isEqualTo(PlayerStatus.ACTIVE);

        // 목록은 상태별로 한 건씩 나뉜다.
        mockMvc.perform(as("operator01", get("/api/approvals?status=PENDING")))
                .andExpect(jsonPath("$.totalElements").value(0));
        for (String state : List.of("APPROVED", "REJECTED", "CANCELLED"))
        {
            mockMvc.perform(as("operator01", get("/api/approvals?status=" + state)))
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
        mockMvc.perform(as("operator01", get("/api/approvals")))
                .andExpect(jsonPath("$.totalElements").value(3));

        // 변경 이력에는 승인된 한 건만 요청자와 승인자와 함께 남는다.
        mockMvc.perform(as("viewer01", get("/api/players/7/audit-logs")))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].field").value("gems"))
                .andExpect(jsonPath("$.items[0].beforeValue").value("500"))
                .andExpect(jsonPath("$.items[0].afterValue").value("300"))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[0].approvedByLoginId").value("supervisor01"));
    }

    @Test
    @DisplayName("승인 뒤 다음 요청은 바뀐 값을 기준으로 처리되고 이력이 순서대로 쌓인다")
    void sequentialApprovalsBuildOnEachOther() throws Exception
    {
        long first = request("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-300}");
        long second = request("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-300}");

        decide("supervisor01", first, "approve", 200);
        // 500에서 300을 뺀 200이 남았으므로 두 번째는 재화가 모자라 승인되지 않고, 요청은 PENDING으로 남는다.
        decide("supervisor01", second, "approve", 409);
        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(200);
        mockMvc.perform(as("operator01", get("/api/approvals/" + second)))
                .andExpect(jsonPath("$.status").value("PENDING"));

        // 모자란 요청도 취소하면 정리된다.
        decide("operator01", second, "cancel", 200);
        mockMvc.perform(as("viewer01", get("/api/players/7/audit-logs")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    /** 승인 API 여섯 개를 존재하지 않는 대상으로 호출해, 권한이 있으면 403이 아닌 업무 오류가 나오게 한다. */
    private static final List<Map.Entry<HttpMethod, String>> APPROVAL_ENDPOINTS = List.of(
            Map.entry(HttpMethod.POST, "/api/approvals"),
            Map.entry(HttpMethod.GET, "/api/approvals"),
            Map.entry(HttpMethod.GET, "/api/approvals/999"),
            Map.entry(HttpMethod.POST, "/api/approvals/999/approve"),
            Map.entry(HttpMethod.POST, "/api/approvals/999/reject"),
            Map.entry(HttpMethod.POST, "/api/approvals/999/cancel"));

    // 레벨별로 허용되는 엔드포인트(APPROVAL_ENDPOINTS의 순서와 같다): 생성, 목록, 상세, 승인, 거절, 취소
    private static final Map<String, boolean[]> ALLOWED = Map.of(
            "viewer01", new boolean[] {false, false, false, false, false, false},
            "operator01", new boolean[] {true, true, true, false, false, true},
            "supervisor01", new boolean[] {true, true, true, true, true, true});

    @Test
    @DisplayName("승인 API 여섯 개의 접근 권한이 레벨별 표와 같고, 로그인하지 않으면 모두 401이다")
    void accessMatrix() throws Exception
    {
        for (var entry : ALLOWED.entrySet())
        {
            String loginId = entry.getKey();
            for (int i = 0; i < APPROVAL_ENDPOINTS.size(); i++)
            {
                var endpoint = APPROVAL_ENDPOINTS.get(i);
                var builder = as(loginId, MockMvcRequestBuilders.request(endpoint.getKey(), endpoint.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"));
                int actual = mockMvc.perform(builder).andReturn().getResponse().getStatus();
                String label = loginId + " " + endpoint.getKey() + " " + endpoint.getValue();
                if (entry.getValue()[i])
                {
                    assertThat(actual).as(label).isNotIn(401, 403);
                }
                else
                {
                    assertThat(actual).as(label).isEqualTo(403);
                }
            }
        }
        for (var endpoint : APPROVAL_ENDPOINTS)
        {
            mockMvc.perform(MockMvcRequestBuilders.request(endpoint.getKey(), endpoint.getValue())
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
    }
}
