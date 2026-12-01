package com.example.admin.api;

import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.service.PlayerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/players")
public class PlayerController
{
    private final PlayerService playerService;

    public PlayerController(PlayerService playerService)
    {
        this.playerService = playerService;
    }

    /**
     * 플레이어 목록 검색. 모든 조건은 선택이고, 없으면 전체를 id 순으로 첫 페이지부터 돌려준다.
     * 결과가 없어도 오류가 아니라 빈 목록과 함께 200으로 응답한다.
     * 잘못된 status 값은 타입 변환 오류로 공통 핸들러가 400으로 바꾼다.
     */
    @GetMapping
    public PageResponse<PlayerResponse> searchPlayers(
            @RequestParam(required = false) String nickname,
            @RequestParam(required = false) PlayerStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size)
    {
        return PageResponse.from(
                playerService.searchPlayers(nickname, status, page, size),
                PlayerResponse::from);
    }

    /** 플레이어 한 명의 상세 정보. 없으면 PlayerService가 NOT_FOUND를 던지고 공통 핸들러가 404로 바꾼다. */
    @GetMapping("/{playerId}")
    public PlayerResponse getPlayer(@PathVariable long playerId)
    {
        return PlayerResponse.from(playerService.getPlayer(playerId));
    }
}
