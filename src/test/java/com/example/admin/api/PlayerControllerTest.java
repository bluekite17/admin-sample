package com.example.admin.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.SecurityConfig;
import com.example.admin.security.TokenStore;
import com.example.admin.service.PlayerService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import com.example.admin.security.WithOperator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// @WebMvcTest는 SecurityConfig를 읽지 않아 Spring Security 기본 설정(모든 요청 인증 필요)이 적용된다.
// 실제 앱과 같은 보안 설정으로 확인하도록 직접 가져온다.
// 이 테스트는 응답 모양만 보므로 로그인한 사용자로 요청한다. 인증 자체는 MeApiIntegrationTest에서 확인한다.
@WebMvcTest(PlayerController.class)
@Import(SecurityConfig.class)
@WithOperator
class PlayerControllerTest
{
    // SecurityConfig가 토큰 필터를 만들 때 필요한 빈들. 이 테스트에서는 쓰이지 않는다.
    @MockitoBean
    private TokenStore tokenStore;

    @MockitoBean
    private OperatorRepository operatorRepository;

    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    // 서비스는 가짜로 바꿔 끼워, 여기서는 HTTP 요청과 응답 모양만 확인한다.
    @MockitoBean
    private PlayerService playerService;

    @Test
    @DisplayName("플레이어 상세를 200과 JSON으로 응답한다")
    void returnsPlayer() throws Exception
    {
        Instant updated = Instant.parse("2026-10-05T12:30:00Z");
        given(playerService.getPlayer(1L))
                .willReturn(new Player(1, "hero", PlayerStatus.LOCKED, 1200, CREATED, updated));

        mockMvc.perform(get("/api/players/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.nickname").value("hero"))
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.gems").value(1200))
                .andExpect(jsonPath("$.createdAt").value("2026-10-01T00:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-10-05T12:30:00Z"));
    }

    @Test
    @DisplayName("없는 플레이어는 404와 NOT_FOUND로 응답한다")
    void missingPlayer() throws Exception
    {
        given(playerService.getPlayer(7L))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=7"));

        mockMvc.perform(get("/api/players/7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Player not found: id=7"));
    }

    @Test
    @DisplayName("ID가 숫자가 아니면 400으로 응답한다")
    void invalidId() throws Exception
    {
        mockMvc.perform(get("/api/players/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("목록은 검색 조건을 서비스에 넘기고 페이지 정보와 함께 응답한다")
    void searchPlayers() throws Exception
    {
        Player player = new Player(3, "SilentFox", PlayerStatus.ACTIVE, 50, CREATED, CREATED);
        given(playerService.searchPlayers("fox", PlayerStatus.ACTIVE, 1, 2))
                .willReturn(new PageImpl<>(List.of(player), PageRequest.of(1, 2), 3));

        mockMvc.perform(get("/api/players")
                        .param("nickname", "fox")
                        .param("status", "ACTIVE")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(3))
                .andExpect(jsonPath("$.items[0].nickname").value("SilentFox"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("조건을 주지 않으면 첫 페이지, 크기 20으로 조회한다")
    void defaultParameters() throws Exception
    {
        given(playerService.searchPlayers(any(), any(), anyInt(), anyInt()))
                .willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/players")).andExpect(status().isOk());

        verify(playerService).searchPlayers(isNull(), isNull(), eq(0), eq(20));
    }

    @Test
    @DisplayName("결과가 없으면 200과 빈 목록으로 응답한다")
    void emptyResult() throws Exception
    {
        given(playerService.searchPlayers(any(), any(), anyInt(), anyInt()))
                .willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/players").param("nickname", "없는이름"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    @DisplayName("알 수 없는 status 값은 400으로 응답한다")
    void invalidStatus() throws Exception
    {
        mockMvc.perform(get("/api/players").param("status", "SLEEPING"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("page나 size가 숫자가 아니면 400으로 응답한다")
    void invalidPaging() throws Exception
    {
        mockMvc.perform(get("/api/players").param("page", "x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("서비스가 입력 오류를 던지면 400과 그 메시지로 응답한다")
    void serviceRejectsPaging() throws Exception
    {
        given(playerService.searchPlayers(any(), any(), anyInt(), anyInt()))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT, "size must be between 1 and 100"));

        mockMvc.perform(get("/api/players").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("size must be between 1 and 100"));
    }

    // 수정 API는 PLAYER_UPDATE 그룹이 있는 OPERATOR로 요청한다. (클래스에 걸린 기본 VIEWER보다 메서드 설정이 우선한다.)
    private static final String JSON = "application/json";

    @Test
    @WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
    @DisplayName("닉네임 수정은 수정된 플레이어를 200으로 응답하고 서비스에 로그인한 운영자 ID와 대상 ID, 닉네임을 넘긴다")
    void updatesPlayer() throws Exception
    {
        Instant updated = Instant.parse("2026-12-01T09:00:00Z");
        given(playerService.updateNickname(3L, 1L, "NightOwl"))
                .willReturn(new Player(1, "NightOwl", PlayerStatus.LOCKED, 1200, CREATED, updated));

        mockMvc.perform(put("/api/players/1").contentType(JSON).content("{\"nickname\":\"NightOwl\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.nickname").value("NightOwl"))
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.gems").value(1200))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-01T09:00:00Z"));

        verify(playerService).updateNickname(3L, 1L, "NightOwl");
    }

    @Test
    @WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
    @DisplayName("정의되지 않은 필드(gems, status 등)가 오면 서비스를 부르지 않고 400으로 거부한다")
    void unknownFieldsAreRejected() throws Exception
    {
        for (String body : List.of(
                "{\"nickname\":\"a\",\"gems\":9999}",
                "{\"nickname\":\"a\",\"status\":\"ACTIVE\"}",
                "{\"nickname\":\"a\",\"id\":2}",
                "{\"gems\":9999}"))
        {
            mockMvc.perform(put("/api/players/1").contentType(JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(playerService);
    }

    @Test
    @WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
    @DisplayName("본문이 없거나 깨진 JSON이면 400이다")
    void badBody() throws Exception
    {
        mockMvc.perform(put("/api/players/1").contentType(JSON))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/players/1").contentType(JSON).content("{not json"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(playerService);
    }

    @Test
    @WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
    @DisplayName("서비스가 입력 오류를 던지면 400과 그 메시지로, 없는 플레이어면 404로 응답한다")
    void serviceErrors() throws Exception
    {
        given(playerService.updateNickname(3L, 1L, "bad name"))
                .willThrow(new DomainException(ErrorCode.INVALID_INPUT,
                        "nickname may contain only letters, digits and underscore"));
        given(playerService.updateNickname(3L, 9L, "NightOwl"))
                .willThrow(new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=9"));

        mockMvc.perform(put("/api/players/1").contentType(JSON).content("{\"nickname\":\"bad name\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("nickname may contain only letters, digits and underscore"));
        mockMvc.perform(put("/api/players/9").contentType(JSON).content("{\"nickname\":\"NightOwl\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @WithOperator(level = OperatorLevel.OPERATOR, operatorId = 3)
    @DisplayName("ID가 숫자가 아니면 400이다")
    void invalidPathId() throws Exception
    {
        mockMvc.perform(put("/api/players/abc").contentType(JSON).content("{\"nickname\":\"a\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("수정 그룹이 없는 VIEWER는 서비스를 부르기 전에 403으로 막힌다")
    void viewerIsForbidden() throws Exception
    {
        mockMvc.perform(put("/api/players/1").contentType(JSON).content("{\"nickname\":\"NightOwl\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.requiredGroup").value("PLAYER_UPDATE"));
        verifyNoInteractions(playerService);
    }
}
