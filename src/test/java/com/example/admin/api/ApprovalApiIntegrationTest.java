package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.ApprovalStatus;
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
 * 승인 요청 생성 API를 로그인으로 받은 실제 토큰으로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/approval-create-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class ApprovalApiIntegrationTest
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
        save(1, "disabled01", OperatorLevel.DISABLED);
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

    private MockHttpServletRequestBuilder create(String loginId, String body) throws Exception
    {
        return post("/api/approvals")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static final String LOCK_PLAYER_7 =
            "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"LOCKED\"}";

    @Test
    @DisplayName("OPERATOR가 상태 변경을 요청하면 PENDING 요청이 만들어지고 플레이어는 바뀌지 않는다")
    void operatorRequestsStatusChange() throws Exception
    {
        String body = mockMvc.perform(create("operator01", LOCK_PLAYER_7))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("STATUS_CHANGE"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.targetPlayerId").value(7))
                .andExpect(jsonPath("$.newStatus").value("LOCKED"))
                .andExpect(jsonPath("$.requestedBy").value(3))
                .andExpect(jsonPath("$.requestedByLoginId").value("operator01"))
                .andExpect(jsonPath("$.requestedAt").isString())
                .andExpect(jsonPath("$.decidedBy").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        int id = JsonPath.read(body, "$.id");
        var response = mockMvc.perform(create("operator01", LOCK_PLAYER_7)).andReturn().getResponse();
        assertThat(response.getHeader("Location")).startsWith("/api/approvals/");

        var stored = approvalRepository.findById((long) id).orElseThrow().toDomain();
        assertThat(stored.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(stored.requestedBy()).isEqualTo(3);
        // 승인되기 전이므로 플레이어도 변경 이력도 그대로이다.
        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().status()).isEqualTo(PlayerStatus.ACTIVE);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("재화 증감 요청은 증감량을 저장하고 잔액은 바뀌지 않는다")
    void requestsGemsAdjust() throws Exception
    {
        mockMvc.perform(create("operator01",
                        "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-500}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gemsDelta").value(-500))
                .andExpect(header().exists("Location"));

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(500);
    }

    @Test
    @DisplayName("SUPERVISOR도 요청할 수 있고 요청자로 기록된다")
    void supervisorCanRequest() throws Exception
    {
        mockMvc.perform(create("supervisor01", LOCK_PLAYER_7))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestedBy").value(4))
                .andExpect(jsonPath("$.requestedByLoginId").value("supervisor01"));
    }

    @Test
    @DisplayName("VIEWER는 403이고 필요한 그룹만 알려 주며 아무것도 저장되지 않는다")
    void viewerIsDenied() throws Exception
    {
        mockMvc.perform(create("viewer01", LOCK_PLAYER_7))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_REQUEST"));

        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void requiresLogin() throws Exception
    {
        mockMvc.perform(post("/api/approvals").contentType(MediaType.APPLICATION_JSON).content(LOCK_PLAYER_7))
                .andExpect(status().isUnauthorized());
        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("비활성 운영자는 로그인할 수 없다")
    void disabledOperatorCannotLogin() throws Exception
    {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"disabled01\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("없는 플레이어는 404, 이미 그 상태이면 409, 음수가 되는 증감은 400이다")
    void businessErrors() throws Exception
    {
        mockMvc.perform(create("operator01",
                        "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":999,\"newStatus\":\"LOCKED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(create("operator01",
                        "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"ACTIVE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mockMvc.perform(create("operator01",
                        "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-501}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("형식이 틀린 본문은 400이다")
    void invalidBodies() throws Exception
    {
        String[] bodies = {
                "{}",
                "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7}",
                "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":7,\"newStatus\":\"LOCKED\",\"gemsDelta\":5}",
                "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":0}",
                "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1.5}",
                "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1,\"requestedBy\":4}",
                "{\"type\":\"DELETE_PLAYER\",\"targetPlayerId\":7}",
                "{\"type\":\"STATUS_CHANGE\",\"targetPlayerId\":0,\"newStatus\":\"LOCKED\"}"
        };
        for (String body : bodies)
        {
            mockMvc.perform(create("operator01", body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("같은 요청을 두 번 보내면 요청이 두 건 만들어진다")
    void duplicatesAreAllowed() throws Exception
    {
        mockMvc.perform(create("operator01", LOCK_PLAYER_7)).andExpect(status().isCreated());
        mockMvc.perform(create("operator01", LOCK_PLAYER_7)).andExpect(status().isCreated());

        assertThat(approvalRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("아직 만들지 않은 승인 API 경로는 기본 거부(403)이다")
    void otherApprovalPathsAreDenied() throws Exception
    {
        String token = login("supervisor01");
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                get("/api/approvals"), get("/api/approvals/1"), post("/api/approvals/1/approve")})
        {
            assertThat(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
    }
}
