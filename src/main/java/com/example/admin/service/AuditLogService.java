package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Operator;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 변경 이력 조회. 이력은 PlayerService가 플레이어를 수정할 때 같은 트랜잭션으로 저장한다.
 */
@Service
public class AuditLogService
{
    // 최근 변경이 먼저 나오게 하고, 같은 시각이면 나중에 저장된 것이 먼저 나오게 번호로 순서를 고정한다.
    // 정렬이 흔들리면 페이지를 넘길 때 같은 이력이 겹쳐 보이거나 빠질 수 있다.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("changedAt"), Sort.Order.desc("id"));

    private final AuditLogRepository auditLogRepository;
    private final PlayerRepository playerRepository;
    private final OperatorRepository operatorRepository;

    public AuditLogService(
            AuditLogRepository auditLogRepository, PlayerRepository playerRepository,
            OperatorRepository operatorRepository)
    {
        this.auditLogRepository = auditLogRepository;
        this.playerRepository = playerRepository;
        this.operatorRepository = operatorRepository;
    }

    /**
     * 플레이어의 변경 이력을 최근 순으로 돌려준다. 이력이 하나도 없으면 오류가 아니라 빈 페이지다.
     * 검사 순서는 ID 형식(400), 페이지 입력(400), 대상 존재(404)이다.
     * 플레이어가 없는 것과 이력이 없는 것은 구별한다. 없는 플레이어의 빈 목록을 돌려주면 ID를 잘못 쓴 것을
     * 알아차리지 못한다.
     *
     * @param page 0부터 시작하는 페이지 번호
     */
    @Transactional(readOnly = true)
    public Page<AuditLogView> getAuditLogs(long playerId, int page, int size)
    {
        if (playerId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "playerId must be 1 or greater");
        }
        var pageable = PageRules.pageable(page, size, NEWEST_FIRST);
        if (!playerRepository.existsById(playerId))
        {
            throw new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=" + playerId);
        }
        return withLoginIds(auditLogRepository.findByTargetPlayerId(playerId, pageable));
    }

    /**
     * 플레이어를 가리지 않고 이력 전체에서 찾아 최근 순으로 돌려준다. 조건은 모두 선택이고, null이면 걸지 않는다.
     * 맞는 이력이 없으면 오류가 아니라 빈 페이지다(조건은 거르는 값이라, 없는 운영자나 플레이어도 404가 아니다).
     * 검사 순서는 번호와 기간(400), 페이지 입력(400)이다. 변경 항목이 비어 있으면 조건을 걸지 않은 것으로 본다.
     *
     * @param operatorId 변경한 운영자(요청자). 승인자로는 찾지 않는다
     * @param from 이 시각 이상
     * @param to 이 시각 미만
     */
    @Transactional(readOnly = true)
    public Page<AuditLogView> searchAuditLogs(
            Long operatorId, Long targetPlayerId, String field, Instant from, Instant to, int page, int size)
    {
        if (operatorId != null && operatorId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "operatorId must be 1 or greater");
        }
        if (targetPlayerId != null && targetPlayerId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "targetPlayerId must be 1 or greater");
        }
        if (from != null && to != null && from.isAfter(to))
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "from must not be after to");
        }
        var pageable = PageRules.pageable(page, size, NEWEST_FIRST);
        String fieldFilter = field == null || field.isBlank() ? null : field.trim();
        return withLoginIds(auditLogRepository.search(operatorId, targetPlayerId, fieldFilter, from, to, pageable));
    }

    /** 이 페이지에 나온 운영자만 한 번에 읽어 로그인 ID를 붙인다(이력마다 따로 읽지 않는다). */
    private Page<AuditLogView> withLoginIds(Page<AuditLogEntity> entities)
    {
        Page<AuditLogEntry> found = entities.map(AuditLogEntity::toDomain);

        var ids = found.stream()
                .flatMap(entry -> java.util.stream.Stream.of(entry.operatorId(), entry.approvedBy()))
                .filter(java.util.Objects::nonNull)
                .distinct().toList();
        Map<Long, String> loginIds = operatorRepository.findAllById(ids).stream()
                .map(OperatorEntity::toDomain)
                .collect(Collectors.toMap(Operator::id, Operator::loginId));
        return found.map(entry -> new AuditLogView(entry, loginIds.get(entry.operatorId()),
                entry.approvedBy() == null ? null : loginIds.get(entry.approvedBy())));
    }
}
