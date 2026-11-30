package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.Player;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 플레이어 조회 같은 업무 흐름을 맡는다. 컨트롤러는 HTTP만, 저장소는 DB만 다루고
 * 둘 사이에서 엔티티를 도메인 모델로 바꾸고 "없음"을 도메인 예외로 바꾸는 일은 여기서 한다.
 */
@Service
public class PlayerService
{
    private final PlayerRepository playerRepository;

    public PlayerService(PlayerRepository playerRepository)
    {
        this.playerRepository = playerRepository;
    }

    @Transactional(readOnly = true)
    public Player getPlayer(long playerId)
    {
        return playerRepository.findById(playerId)
                .map(PlayerEntity::toDomain)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=" + playerId));
    }
}
