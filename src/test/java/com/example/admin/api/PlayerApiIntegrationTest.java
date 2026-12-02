package com.example.admin.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import com.example.admin.security.WithOperator;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 컨트롤러, 서비스, 저장소, 실제 SQLite, JSON 변환을 모두 실제로 연결해 조회 API를 확인한다.
 * 다른 테스트들은 일부를 가짜로 바꾸거나 계층 하나만 보지만, 여기서는 요청부터 응답까지 한 번에 본다.
 * 개발용 DB(admin-sample.db)를 건드리지 않도록 target 아래 별도 파일을 쓴다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
// 플레이어 조회 동작을 보는 테스트라 로그인한 사용자로 요청한다. 인증 자체는 MeApiIntegrationTest에서 확인한다.
@WithOperator
class PlayerApiIntegrationTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant UPDATED = Instant.parse("2026-10-05T12:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlayerRepository playerRepository;

    // @SpringBootTest는 테스트가 끝나도 되돌리지 않으므로, 매번 비우고 같은 데이터로 시작한다.
    @BeforeEach
    void saveSamples()
    {
        playerRepository.deleteAllInBatch();
        save(1, "SilentFox", PlayerStatus.ACTIVE, 1200, CREATED, UPDATED);
        save(2, "silentOwl", PlayerStatus.LOCKED, 0, CREATED, CREATED);
        save(3, "PixelFox", PlayerStatus.ACTIVE, 99, CREATED, CREATED);
        save(4, "별빛사냥꾼", PlayerStatus.LOCKED, 8800, CREATED, CREATED);
        save(5, "NightOwl", PlayerStatus.ACTIVE, 42, CREATED, CREATED);
    }

    private void save(long id, String nickname, PlayerStatus status, long gems, Instant created, Instant updated)
    {
        playerRepository.save(PlayerEntity.from(new Player(id, nickname, status, gems, created, updated)));
    }

    @Test
    @DisplayName("상세 조회는 DB에 저장된 값을 그대로 응답한다")
    void detail() throws Exception
    {
        mockMvc.perform(get("/api/players/1"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.nickname").value("SilentFox"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.gems").value(1200))
                .andExpect(jsonPath("$.createdAt").value("2026-10-01T00:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-10-05T12:30:00Z"));
    }

    @Test
    @DisplayName("한글 닉네임도 깨지지 않고 응답한다")
    void koreanNickname() throws Exception
    {
        mockMvc.perform(get("/api/players/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("별빛사냥꾼"))
                .andExpect(jsonPath("$.status").value("LOCKED"));
    }

    @Test
    @DisplayName("없는 플레이어는 404와 NOT_FOUND로 응답한다")
    void detailNotFound() throws Exception
    {
        mockMvc.perform(get("/api/players/999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("0 이하의 ID는 만들 수 없는 값이라 400으로 응답한다")
    void nonPositiveIdIsInvalid() throws Exception
    {
        mockMvc.perform(get("/api/players/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("playerId must be 1 or greater"));
        mockMvc.perform(get("/api/players/-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("ID가 숫자가 아니거나 범위를 넘으면 400으로 응답한다")
    void invalidId() throws Exception
    {
        mockMvc.perform(get("/api/players/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/players/99999999999999999999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("조건 없이 조회하면 id 순서로 첫 페이지를 응답한다")
    void listDefault() throws Exception
    {
        mockMvc.perform(get("/api/players"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].id").value(1))
                .andExpect(jsonPath("$.items[4].id").value(5))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    @DisplayName("닉네임과 상태로 검색한다")
    void search() throws Exception
    {
        mockMvc.perform(get("/api/players").param("nickname", "OWL").param("status", "LOCKED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(2))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("페이지를 나눠 조회한다")
    void paging() throws Exception
    {
        mockMvc.perform(get("/api/players").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(3))
                .andExpect(jsonPath("$.items[1].id").value(4))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    @DisplayName("검색 결과가 없으면 404가 아니라 200과 빈 목록이다")
    void emptyResult() throws Exception
    {
        mockMvc.perform(get("/api/players").param("nickname", "없는이름"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    @DisplayName("size가 범위를 벗어나면 400과 이유를 응답한다")
    void invalidSize() throws Exception
    {
        mockMvc.perform(get("/api/players").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("size must be between 1 and 100"));
    }

    @Test
    @DisplayName("status는 대소문자를 구분하므로 소문자는 400이다")
    void lowercaseStatusIsRejected() throws Exception
    {
        mockMvc.perform(get("/api/players").param("status", "active"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("모르는 쿼리 파라미터는 무시한다")
    void unknownParameterIsIgnored() throws Exception
    {
        mockMvc.perform(get("/api/players").param("foo", "bar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    @DisplayName("규칙에 없는 메서드(POST)는 405가 아니라 403으로 거부한다")
    void postIsDenied() throws Exception
    {
        // 접근 규칙에 없는 API는 기본 거부라서, 요청이 컨트롤러에 닿기 전에 막힌다.
        mockMvc.perform(post("/api/players"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }
}
