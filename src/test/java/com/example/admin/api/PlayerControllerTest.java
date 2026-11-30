package com.example.admin.api;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.service.PlayerService;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PlayerController.class)
class PlayerControllerTest
{
    @Autowired
    private MockMvc mockMvc;

    // 서비스는 가짜로 바꿔 끼워, 여기서는 HTTP 요청과 응답 모양만 확인한다.
    @MockitoBean
    private PlayerService playerService;

    @Test
    @DisplayName("플레이어 상세를 200과 JSON으로 응답한다")
    void returnsPlayer() throws Exception
    {
        Instant created = Instant.parse("2026-10-01T00:00:00Z");
        Instant updated = Instant.parse("2026-10-05T12:30:00Z");
        given(playerService.getPlayer(1L))
                .willReturn(new Player(1, "hero", PlayerStatus.LOCKED, 1200, created, updated));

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
}
