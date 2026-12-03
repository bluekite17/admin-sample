package com.example.admin.api;

import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.security.OperatorPrincipal;
import com.example.admin.service.PlayerService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    /**
     * 플레이어 닉네임 수정. PUT이라 요청 본문이 이 API로 바꿀 수 있는 필드 전체를 담아야 하고, 그 필드는
     * 닉네임 하나다(없으면 400). 잠금 상태와 재화는 요청 형식에 없고, 보내면 400으로 거부한다.
     * 수정된 플레이어를 200으로 돌려준다. 이 API를 쓰려면 PLAYER_UPDATE 그룹이 필요하다(SecurityConfig).
     * 요청한 운영자는 토큰으로 확인된 로그인 사용자이고, 변경 이력에 수정한 사람으로 기록된다.
     * 요청 본문으로 운영자를 받지 않으므로 다른 사람 이름으로 수정할 수 없다.
     */
    @PutMapping("/{playerId}")
    public PlayerResponse updatePlayer(
            @AuthenticationPrincipal OperatorPrincipal principal,
            @PathVariable long playerId,
            @RequestBody UpdatePlayerRequest request)
    {
        return PlayerResponse.from(playerService.updateNickname(principal.operatorId(), playerId, request.nickname()));
    }

    /** 플레이어 한 명의 상세 정보. 없으면 PlayerService가 NOT_FOUND를 던지고 공통 핸들러가 404로 바꾼다. */
    @GetMapping("/{playerId}")
    public PlayerResponse getPlayer(@PathVariable long playerId)
    {
        return PlayerResponse.from(playerService.getPlayer(playerId));
    }
}
