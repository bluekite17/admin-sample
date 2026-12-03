package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 플레이어 조회 같은 업무 흐름을 맡는다. 컨트롤러는 HTTP만, 저장소는 DB만 다루고
 * 둘 사이에서 엔티티를 도메인 모델로 바꾸고 "없음"을 도메인 예외로 바꾸는 일은 여기서 한다.
 */
@Service
public class PlayerService
{
    public static final int MAX_PAGE_SIZE = 100;

    // PlayerRepository.search의 escape '!'와 같은 문자여야 한다.
    private static final char LIKE_ESCAPE = '!';

    /**
     * 변경 이력에 적는 필드 이름. 플레이어 응답(JSON)의 필드 이름과 같게 맞춘다.
     * 이력 조회 API가 이 값을 그대로 내보내므로 바꾸면 API 응답이 달라진다.
     */
    public static final String FIELD_NICKNAME = "nickname";

    private final PlayerRepository playerRepository;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    public PlayerService(PlayerRepository playerRepository, AuditLogRepository auditLogRepository, Clock clock)
    {
        this.playerRepository = playerRepository;
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Player getPlayer(long playerId)
    {
        return load(playerId);
    }

    /**
     * 플레이어의 닉네임을 바꾸고 바뀐 플레이어를 돌려준다. 바꿀 수 있는 값은 닉네임뿐이고 잠금 상태와 재화는
     * 건드리지 않는다. 앞뒤 공백은 떼어 저장한다.
     *
     * <p>닉네임 수정과 변경 이력 저장은 이 메서드의 트랜잭션 하나로 묶인다. 둘 중 하나라도 실패하면(예외가 나면)
     * 함께 되돌려져서, 이력 없이 바뀐 닉네임이나 바뀐 적 없는 닉네임의 이력이 남지 않는다.
     * 이력에 들어가는 시각은 플레이어의 수정 시각과 같은 값이다.
     *
     * <p>검사 순서는 ID 형식(400), 대상 존재(404), 새 닉네임 규칙(400)이다. 닉네임 규칙은 도메인 모델
     * {@link Player}가 갖고 있어서, 대상을 읽어 온 뒤 새 값을 넣어 보는 과정에서 검증된다.
     * 정규화한 새 닉네임이 지금과 같으면 바뀐 것이 없으므로 아무것도 쓰지 않는다(이력도, 수정 시각도).
     *
     * @param operatorId 수정한 운영자. 이력에 기록된다.
     */
    @Transactional
    public Player updateNickname(long operatorId, long playerId, String nickname)
    {
        Player current = load(playerId);

        // SQLite가 밀리초까지만 저장하므로 미리 밀리초로 맞춘다. 그렇지 않으면 수정 응답의 시각과
        // 다음 조회에서 읽은 시각이 소수점 아래에서 달라진다.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Player updated = current.withNickname(nickname, now);
        if (updated.nickname().equals(current.nickname()))
        {
            return current;
        }

        // 이력 항목을 먼저 만든다. 운영자 ID 같은 값이 잘못되었다면 아무것도 저장하기 전에 여기서 실패한다.
        AuditLogEntry entry = new AuditLogEntry(
                operatorId, playerId, now, FIELD_NICKNAME, current.nickname(), updated.nickname());
        playerRepository.save(PlayerEntity.from(updated));
        auditLogRepository.save(AuditLogEntity.from(entry));
        return updated;
    }

    private Player load(long playerId)
    {
        // ID는 1 이상으로만 만들어진다. 0이나 음수는 "없는 대상"이 아니라 잘못된 입력이다.
        if (playerId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "playerId must be 1 or greater");
        }
        return playerRepository.findById(playerId)
                .map(PlayerEntity::toDomain)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=" + playerId));
    }

    /**
     * 닉네임(일부 일치, 영문 대소문자 무시)과 상태로 검색한다. 조건이 없으면 전체를 돌려준다.
     * 페이지 사이에 순서가 흔들리지 않도록 정렬은 id 오름차순으로 고정한다.
     *
     * @param page 0부터 시작하는 페이지 번호
     */
    @Transactional(readOnly = true)
    public Page<Player> searchPlayers(String nickname, PlayerStatus status, int page, int size)
    {
        if (page < 0)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "page must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT,
                    "size must be between 1 and " + MAX_PAGE_SIZE);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by("id"));
        return playerRepository.search(toLikePattern(nickname), status, pageable)
                .map(PlayerEntity::toDomain);
    }

    /** 비어 있으면 조건 없음(null)으로, 아니면 "포함" 검색용 LIKE 패턴으로 바꾼다. */
    private static String toLikePattern(String nickname)
    {
        if (nickname == null || nickname.isBlank())
        {
            return null;
        }
        // 사용자가 입력한 %, _ 가 와일드카드로 해석되지 않도록 이스케이프 문자를 앞에 붙인다.
        String escaped = nickname.strip()
                .replace(String.valueOf(LIKE_ESCAPE), LIKE_ESCAPE + "" + LIKE_ESCAPE)
                .replace("%", LIKE_ESCAPE + "%")
                .replace("_", LIKE_ESCAPE + "_");
        return "%" + escaped + "%";
    }
}
