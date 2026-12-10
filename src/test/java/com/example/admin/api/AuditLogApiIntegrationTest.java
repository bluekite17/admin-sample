package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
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

/**
 * 수정 API로 닉네임을 바꾸고 변경 이력 조회 API로 다시 읽는 흐름을, 로그인으로 받은 실제 토큰으로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/audit-query-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class AuditLogApiIntegrationTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp()
    {
        // 이력과 요청을 먼저 지우고, 운영자와 플레이어를 나중에 지운다.
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        save(1, "disabled01", OperatorLevel.DISABLED);
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
        playerRepository.save(PlayerEntity.from(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 500, CREATED, CREATED)));
        playerRepository.save(PlayerEntity.from(new Player(8, "PixelCat", PlayerStatus.ACTIVE, 0, CREATED, CREATED)));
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

    private void rename(String loginId, long playerId, String nickname) throws Exception
    {
        mockMvc.perform(put("/api/players/" + playerId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + nickname + "\"}"))
                .andExpect(status().isOk());
        // 이력의 시각은 밀리초 단위라, 연달아 바꾼 이력이 같은 시각이 되는 일이 없도록 잠깐 둔다.
        Thread.sleep(5);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder history(
            String loginId, String path) throws Exception
    {
        return get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId));
    }

    @Test
    @DisplayName("수정 API로 바꾼 내용이 최근 순으로, 수정한 운영자와 함께 이력 조회에 나온다")
    void editThenRead() throws Exception
    {
        rename("operator01", 7, "NightOwl");
        rename("supervisor01", 7, "DayOwl");

        mockMvc.perform(history("viewer01", "/api/players/7/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items", hasSize(2)))
                // 최근 변경이 먼저다.
                .andExpect(jsonPath("$.items[0].targetPlayerId").value(7))
                .andExpect(jsonPath("$.items[0].operatorId").value(4))
                .andExpect(jsonPath("$.items[0].operatorLoginId").value("supervisor01"))
                .andExpect(jsonPath("$.items[0].field").value("nickname"))
                .andExpect(jsonPath("$.items[0].beforeValue").value("NightOwl"))
                .andExpect(jsonPath("$.items[0].afterValue").value("DayOwl"))
                .andExpect(jsonPath("$.items[1].operatorId").value(3))
                .andExpect(jsonPath("$.items[1].operatorLoginId").value("operator01"))
                .andExpect(jsonPath("$.items[1].beforeValue").value("SilentFox"))
                .andExpect(jsonPath("$.items[1].afterValue").value("NightOwl"))
                .andExpect(jsonPath("$.items[0].changedAt").isString());
    }

    @Test
    @DisplayName("이력은 해당 플레이어의 것만 나온다")
    void onlyOwnHistory() throws Exception
    {
        rename("operator01", 7, "NightOwl");
        rename("operator01", 8, "PixelDog");

        mockMvc.perform(history("viewer01", "/api/players/8/audit-logs"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].afterValue").value("PixelDog"));
    }

    @Test
    @DisplayName("page와 size로 나눠 읽을 수 있다")
    void paging() throws Exception
    {
        for (String nickname : new String[] {"Name1", "Name2", "Name3"})
        {
            rename("operator01", 7, nickname);
        }

        mockMvc.perform(history("operator01", "/api/players/7/audit-logs?page=0&size=2"))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].afterValue").value("Name3"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(history("operator01", "/api/players/7/audit-logs?page=1&size=2"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].afterValue").value("Name1"));
    }

    @Test
    @DisplayName("이력이 없는 플레이어는 200과 빈 목록이다")
    void emptyHistory() throws Exception
    {
        mockMvc.perform(history("viewer01", "/api/players/7/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    @DisplayName("같은 닉네임으로 수정하거나 거부된 수정은 이력에 나오지 않는다")
    void noiseIsNotRecorded() throws Exception
    {
        rename("operator01", 7, "SilentFox");
        mockMvc.perform(put("/api/players/7")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("operator01"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"has space\"}"));

        mockMvc.perform(history("viewer01", "/api/players/7/audit-logs"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("없는 플레이어는 404, ID나 페이지 값이 잘못되면 400이다")
    void errors() throws Exception
    {
        mockMvc.perform(history("viewer01", "/api/players/999/audit-logs"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(history("viewer01", "/api/players/0/audit-logs"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(history("viewer01", "/api/players/7/audit-logs?size=101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(history("viewer01", "/api/players/7/audit-logs?page=-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("조회 그룹이 있는 VIEWER, OPERATOR, SUPERVISOR는 모두 읽을 수 있다")
    void everyActiveLevelCanRead() throws Exception
    {
        for (String loginId : new String[] {"viewer01", "operator01", "supervisor01"})
        {
            assertThat(mockMvc.perform(history(loginId, "/api/players/7/audit-logs"))
                    .andReturn().getResponse().getStatus()).as(loginId).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void requiresLogin() throws Exception
    {
        mockMvc.perform(get("/api/players/7/audit-logs")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("이력 조회는 읽기 전용이라 POST, PUT, DELETE는 거부된다")
    void readOnly() throws Exception
    {
        String token = login("supervisor01");
        for (var request : new org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder[] {
                post("/api/players/7/audit-logs"),
                put("/api/players/7/audit-logs"),
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/players/7/audit-logs")})
        {
            assertThat(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andReturn().getResponse().getStatus()).isEqualTo(403);
        }
        assertThat(auditLogRepository.count()).isZero();
    }
}
