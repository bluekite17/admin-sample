package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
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
 * 닉네임 수정이 변경 이력에 "누가" 바꿨는지 제대로 남기는지, 로그인으로 받은 실제 토큰으로 확인한다.
 * 이력 저장 로직 자체는 PlayerUpdateServiceTest에서 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/audit-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class PlayerAuditIntegrationTest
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
        operatorRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        auditLogRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
        playerRepository.save(PlayerEntity.from(
                new Player(7, "SilentFox", PlayerStatus.ACTIVE, 500, CREATED, CREATED)));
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

    private int updateNickname(String loginId, String nickname) throws Exception
    {
        return mockMvc.perform(put("/api/players/7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(loginId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + nickname + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private List<AuditLogEntry> history()
    {
        return auditLogRepository.findAll().stream().map(AuditLogEntity::toDomain).toList();
    }

    @Test
    @DisplayName("수정한 운영자는 요청한 사람의 토큰으로 정해져 이력에 기록된다")
    void recordsLoggedInOperator() throws Exception
    {
        assertThat(updateNickname("operator01", "NightOwl")).isEqualTo(200);
        assertThat(updateNickname("supervisor01", "DayOwl")).isEqualTo(200);

        assertThat(history()).extracting(AuditLogEntry::operatorId, AuditLogEntry::beforeValue, AuditLogEntry::afterValue)
                .containsExactlyInAnyOrder(
                        org.assertj.core.api.Assertions.tuple(3L, "SilentFox", "NightOwl"),
                        org.assertj.core.api.Assertions.tuple(4L, "NightOwl", "DayOwl"));
    }

    @Test
    @DisplayName("요청 본문에 운영자를 실어 보내도 받아들이지 않아 다른 사람 이름으로 남길 수 없다")
    void operatorCannotBeSpoofed() throws Exception
    {
        mockMvc.perform(put("/api/players/7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("operator01"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"NightOwl\",\"operatorId\":4}"))
                .andExpect(status().isBadRequest());

        assertThat(history()).isEmpty();
        assertThat(playerRepository.findById(7L).orElseThrow().toDomain().nickname()).isEqualTo("SilentFox");
    }

    @Test
    @DisplayName("수정이 거부되면(VIEWER 403, 규칙 위반 400, 없는 플레이어 404) 이력도 남지 않는다")
    void rejectedUpdatesLeaveNoHistory() throws Exception
    {
        assertThat(updateNickname("viewer01", "NightOwl")).isEqualTo(403);
        assertThat(updateNickname("operator01", "has space")).isEqualTo(400);
        assertThat(mockMvc.perform(put("/api/players/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + login("operator01"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"NightOwl\"}"))
                .andReturn().getResponse().getStatus()).isEqualTo(404);

        assertThat(history()).isEmpty();
    }

    @Test
    @DisplayName("같은 닉네임으로 수정하면 200이지만 이력은 남지 않는다")
    void sameNicknameLeavesNoHistory() throws Exception
    {
        assertThat(updateNickname("operator01", "SilentFox")).isEqualTo(200);

        assertThat(history()).isEmpty();
    }
}
