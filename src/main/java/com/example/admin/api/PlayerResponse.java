package com.example.admin.api;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import java.time.Instant;

/**
 * 플레이어 조회 응답. 도메인 모델을 그대로 내보내지 않고 응답용 record를 따로 둬서,
 * 도메인이 바뀌어도 API 응답 모양이 의도 없이 바뀌지 않게 한다.
 */
public record PlayerResponse(
        long id,
        String nickname,
        PlayerStatus status,
        long gems,
        Instant createdAt,
        Instant updatedAt)
{
    public static PlayerResponse from(Player player)
    {
        return new PlayerResponse(
                player.id(),
                player.nickname(),
                player.status(),
                player.gems(),
                player.createdAt(),
                player.updatedAt());
    }
}
