package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
    @DisplayName("아직 만들지 않은 승인 API 경로와 다른 메서드는 기본 거부(403)이다")
    void otherApprovalPathsAreDenied() throws Exception
    {
        String token = login("supervisor01");
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post("/api/approvals/1"), post("/api/approvals/1/other"), delete("/api/approvals/1"), put("/api/approvals/1"),
                get("/api/approvals/1/approve"), put("/api/approvals/1/approve"),
                get("/api/approvals/1/reject"), delete("/api/approvals/1/cancel")})
        {
            assertThat(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
    }

    // ---- 조회 ----

    private long createAs(String loginId, String body) throws Exception
    {
        String response = mockMvc.perform(create(loginId, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        // 요청 시각은 밀리초 단위라, 연달아 만든 요청이 같은 시각이 되는 일이 없도록 잠깐 둔다.
        Thread.sleep(5);
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder read(String loginId, String path) throws Exception
    {
        return get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    @Test
    @DisplayName("요청한 내용이 목록에 최근 순으로, 요청한 운영자와 함께 나온다")
    void listShowsCreatedRequests() throws Exception
    {
        createAs("operator01", LOCK_PLAYER_7);
        createAs("supervisor01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-500}");

        mockMvc.perform(read("operator01", "/api/approvals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].type").value("GEMS_ADJUST"))
                .andExpect(jsonPath("$.items[0].requestedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[1].type").value("STATUS_CHANGE"))
                .andExpect(jsonPath("$.items[1].requestedByLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[1].status").value("PENDING"));
    }

    @Test
    @DisplayName("다른 운영자가 만든 요청도 OPERATOR와 SUPERVISOR가 볼 수 있다")
    void everyoneWithReadGroupSeesAllRequests() throws Exception
    {
        long id = createAs("supervisor01", LOCK_PLAYER_7);

        for (String loginId : new String[] {"operator01", "supervisor01"})
        {
            mockMvc.perform(read(loginId, "/api/approvals/" + id))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.requestedByLoginId").value("supervisor01"));
        }
    }

    @Test
    @DisplayName("status로 거르고, page와 size로 나눠 읽을 수 있다")
    void filterAndPaging() throws Exception
    {
        createAs("operator01", LOCK_PLAYER_7);
        createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":1}");
        createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":2}");

        mockMvc.perform(read("operator01", "/api/approvals?status=PENDING&page=0&size=2"))
                .andExpect(jsonPath("$.items", org.hamcrest.Matchers.hasSize(2)))
                .andExpect(jsonPath("$.items[0].gemsDelta").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(read("operator01", "/api/approvals?status=PENDING&page=1&size=2"))
                .andExpect(jsonPath("$.items", org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.items[0].type").value("STATUS_CHANGE"));
        // 처리된 요청이 아직 없으므로 다른 상태는 빈 목록이다.
        mockMvc.perform(read("operator01", "/api/approvals?status=APPROVED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", org.hamcrest.Matchers.hasSize(0)))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    @DisplayName("상세 조회는 한 건을 돌려주고, 없으면 404, ID가 잘못되면 400이다")
    void detailAndErrors() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        mockMvc.perform(read("operator01", "/api/approvals/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("LOCKED"))
                .andExpect(jsonPath("$.decidedBy").doesNotExist());
        mockMvc.perform(read("operator01", "/api/approvals/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(read("operator01", "/api/approvals/0")).andExpect(status().isBadRequest());
        mockMvc.perform(read("operator01", "/api/approvals/abc")).andExpect(status().isBadRequest());
        mockMvc.perform(read("operator01", "/api/approvals?status=DONE")).andExpect(status().isBadRequest());
        mockMvc.perform(read("operator01", "/api/approvals?size=101")).andExpect(status().isBadRequest());
        mockMvc.perform(read("operator01", "/api/approvals?page=-1")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("VIEWER는 승인 요청을 조회할 수 없고(403), 로그인하지 않으면 401이다")
    void readAccessControl() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        for (String path : new String[] {"/api/approvals", "/api/approvals/" + id})
        {
            mockMvc.perform(read("viewer01", path))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_READ"));
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    // ---- 승인 ----

    private MockHttpServletRequestBuilder approve(String loginId, long id) throws Exception
    {
        return post("/api/approvals/" + id + "/approve")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    @Test
    @DisplayName("SUPERVISOR가 상태 변경 요청을 승인하면 플레이어가 바뀌고 요청은 APPROVED가 된다")
    void supervisorApprovesStatusChange() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        mockMvc.perform(approve("supervisor01", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.requestedByLoginId").value("operator01"))
                .andExpect(jsonPath("$.decidedBy").value(4))
                .andExpect(jsonPath("$.decidedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.decidedAt").isString());

        var player = playerRepository.findById(7L).orElseThrow().toDomain();
        assertThat(player.status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(player.gems()).isEqualTo(500);
        // 승인된 결과는 상세 조회와 목록 필터에도 나온다.
        mockMvc.perform(read("operator01", "/api/approvals/" + id))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mockMvc.perform(read("operator01", "/api/approvals?status=APPROVED"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(read("operator01", "/api/approvals?status=PENDING"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("재화 증감을 승인하면 변경 이력 조회에 요청자와 승인자가 함께 나온다")
    void approvedChangeAppearsInAuditLog() throws Exception
    {
        long id = createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-200}");
        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isOk());

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(300);
        mockMvc.perform(read("viewer01", "/api/players/7/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].field").value("gems"))
                .andExpect(jsonPath("$.items[0].beforeValue").value("500"))
                .andExpect(jsonPath("$.items[0].afterValue").value("300"))
                .andExpect(jsonPath("$.items[0].operatorId").value(3))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[0].approvedBy").value(4))
                .andExpect(jsonPath("$.items[0].approvedByLoginId").value("supervisor01"));
    }

    @Test
    @DisplayName("OPERATOR와 VIEWER는 승인할 수 없고(403) 아무것도 바뀌지 않는다")
    void onlySupervisorCanApprove() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        for (String loginId : new String[] {"operator01", "viewer01"})
        {
            mockMvc.perform(approve(loginId, id))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_DECIDE"));
        }
        mockMvc.perform(post("/api/approvals/" + id + "/approve")).andExpect(status().isUnauthorized());

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().status()).isEqualTo(PlayerStatus.ACTIVE);
        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("SUPERVISOR는 자기가 만든 요청도 승인할 수 있다(자기전결)")
    void supervisorCanApproveOwnRequest() throws Exception
    {
        long id = createAs("supervisor01", LOCK_PLAYER_7);

        mockMvc.perform(approve("supervisor01", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.requestedByLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.decidedByLoginId").value("supervisor01"));

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 승인된 요청을 다시 승인하면 409이고 변경은 한 번만 적용된다")
    void approvingTwiceIsConflict() throws Exception
    {
        long id = createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":100}");
        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isOk());

        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isConflict());

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(600);
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("요청한 뒤 플레이어가 바뀌어 적용할 수 없으면 409이고 요청은 PENDING으로 남는다")
    void conflictWhenPlayerChangedSinceRequest() throws Exception
    {
        long id = createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-400}");
        PlayerEntity stored = playerRepository.findById(7L).orElseThrow();
        stored.updateFrom(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 100, CREATED, CREATED));
        playerRepository.save(stored);

        mockMvc.perform(approve("supervisor01", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(100);
        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("없는 요청은 404, ID가 잘못되면 400이다")
    void approveNotFoundAndInvalidId() throws Exception
    {
        mockMvc.perform(approve("supervisor01", 9999)).andExpect(status().isNotFound());
        mockMvc.perform(approve("supervisor01", 0)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/approvals/abc/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("supervisor01")))
                .andExpect(status().isBadRequest());
    }

    // ---- 거절과 취소 ----

    private MockHttpServletRequestBuilder reject(String loginId, long id, String body) throws Exception
    {
        MockHttpServletRequestBuilder request = post("/api/approvals/" + id + "/reject")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
        return body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder cancel(String loginId, long id) throws Exception
    {
        return post("/api/approvals/" + id + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    @Test
    @DisplayName("SUPERVISOR가 사유와 함께 거절하면 REJECTED가 되고 플레이어와 이력은 바뀌지 않는다")
    void supervisorRejects() throws Exception
    {
        long id = createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-200}");

        mockMvc.perform(reject("supervisor01", id, "{\"reason\":\"재확인 필요\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reason").value("재확인 필요"))
                .andExpect(jsonPath("$.decidedByLoginId").value("supervisor01"));

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(500);
        assertThat(auditLogRepository.count()).isZero();
        mockMvc.perform(read("operator01", "/api/approvals?status=REJECTED")).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(read("operator01", "/api/approvals/" + id)).andExpect(jsonPath("$.reason").value("재확인 필요"));
    }

    @Test
    @DisplayName("본문 없이도 거절할 수 있고, 거절된 요청은 승인도 다시 거절도 할 수 없다")
    void rejectWithoutBodyThenFinal() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        mockMvc.perform(reject("supervisor01", id, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reason").doesNotExist());
        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isConflict());
        mockMvc.perform(reject("supervisor01", id, "{}")).andExpect(status().isConflict());

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().status()).isEqualTo(PlayerStatus.ACTIVE);
    }

    @Test
    @DisplayName("거절 본문이 잘못되면 400이고 요청은 PENDING으로 남는다")
    void rejectInvalidBody() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        mockMvc.perform(reject("supervisor01", id, "{\"reason\":\"" + "가".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(reject("supervisor01", id, "{\"reason\":\"x\",\"status\":\"APPROVED\"}"))
                .andExpect(status().isBadRequest());

        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("OPERATOR와 VIEWER는 거절할 수 없다(403)")
    void onlySupervisorCanReject() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        for (String loginId : new String[] {"operator01", "viewer01"})
        {
            mockMvc.perform(reject(loginId, id, null))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_DECIDE"));
        }
        mockMvc.perform(post("/api/approvals/" + id + "/reject")).andExpect(status().isUnauthorized());
        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("요청한 본인은 취소할 수 있고 취소한 요청은 승인할 수 없다")
    void requesterCancels() throws Exception
    {
        long id = createAs("operator01", "{\"type\":\"GEMS_ADJUST\",\"targetPlayerId\":7,\"gemsDelta\":-200}");

        mockMvc.perform(cancel("operator01", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.decidedBy").value(3))
                .andExpect(jsonPath("$.decidedByLoginId").value("operator01"));
        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isConflict());

        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().gems()).isEqualTo(500);
        assertThat(auditLogRepository.count()).isZero();
        mockMvc.perform(read("operator01", "/api/approvals?status=CANCELLED")).andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("다른 운영자는 SUPERVISOR여도 남의 요청을 취소할 수 없다(403)")
    void othersCannotCancel() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);

        mockMvc.perform(cancel("supervisor01", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.requiredGroup").doesNotExist());

        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("승인된 요청은 본인도 취소할 수 없고(409), VIEWER는 취소 자체를 할 수 없고, 로그인하지 않으면 401이다")
    void cancelRestrictions() throws Exception
    {
        long id = createAs("operator01", LOCK_PLAYER_7);
        mockMvc.perform(approve("supervisor01", id)).andExpect(status().isOk());

        mockMvc.perform(cancel("operator01", id)).andExpect(status().isConflict());
        mockMvc.perform(cancel("viewer01", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("APPROVAL_REQUEST"));
        mockMvc.perform(post("/api/approvals/" + id + "/cancel")).andExpect(status().isUnauthorized());

        assertThat(approvalRepository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.APPROVED);
    }

    @Test
    @DisplayName("거절과 취소에서도 없는 요청은 404, ID가 잘못되면 400이다")
    void rejectAndCancelNotFound() throws Exception
    {
        mockMvc.perform(reject("supervisor01", 9999, null)).andExpect(status().isNotFound());
        mockMvc.perform(cancel("operator01", 9999)).andExpect(status().isNotFound());
        mockMvc.perform(reject("supervisor01", 0, null)).andExpect(status().isBadRequest());
        mockMvc.perform(cancel("operator01", 0)).andExpect(status().isBadRequest());
    }
}
