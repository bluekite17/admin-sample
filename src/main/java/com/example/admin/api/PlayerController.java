package com.example.admin.api;

import com.example.admin.service.PlayerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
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

    /** 플레이어 한 명의 상세 정보. 없으면 PlayerService가 NOT_FOUND를 던지고 공통 핸들러가 404로 바꾼다. */
    @GetMapping("/{playerId}")
    public PlayerResponse getPlayer(@PathVariable long playerId)
    {
        return PlayerResponse.from(playerService.getPlayer(playerId));
    }
}
