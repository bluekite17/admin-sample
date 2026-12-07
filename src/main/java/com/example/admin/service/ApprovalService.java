package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.ApprovalRequestEntity;
import com.example.admin.persistence.ApprovalRequestRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 승인 요청의 생성과 처리 흐름을 맡는다. 이 샘플을 위해 설계한 정책이다.
 * 요청의 상태가 어떻게 바뀔 수 있는지는 도메인 모델 {@link ApprovalRequest}가 갖고 있고,
 * 여기서는 대상 플레이어를 읽어 오고 저장하는 일을 한다.
 */
@Service
public class ApprovalService
{
    private final ApprovalRequestRepository approvalRepository;
    private final PlayerRepository playerRepository;
    private final OperatorRepository operatorRepository;
    private final Clock clock;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository, PlayerRepository playerRepository,
            OperatorRepository operatorRepository, Clock clock)
    {
        this.approvalRepository = approvalRepository;
        this.playerRepository = playerRepository;
        this.operatorRepository = operatorRepository;
        this.clock = clock;
    }

    /**
     * 승인이 필요한 변경을 요청한다. 저장된 요청은 PENDING이고, 이 시점에는 플레이어가 바뀌지 않는다.
     *
     * <p>검사 순서는 요청 형식(400), 대상 플레이어 존재(404), 지금 상태에서 의미 있는 요청인지(409 또는 400)이다.
     * 의미 없는 요청은 승인자가 처리하기 전에 요청한 사람에게 바로 알려 준다.
     * <ul>
     *   <li>상태 변경: 이미 그 상태이면 CONFLICT</li>
     *   <li>재화 증감: 지금 잔액에 더했을 때 음수가 되면 INVALID_INPUT</li>
     * </ul>
     * 같은 조건은 승인할 때 대상의 그때 상태로 다시 확인한다(그 사이에 바뀔 수 있다).
     * 같은 플레이어에 같은 종류의 PENDING 요청이 이미 있어도 막지 않는다.
     *
     * @param operatorId 요청한 운영자. 토큰으로 확인된 로그인 사용자이다.
     */
    @Transactional
    public ApprovalView requestApproval(
            long operatorId, ApprovalType type, Long targetPlayerId,
            PlayerStatus newStatus, Long gemsDelta)
    {
        if (type == null)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "type must not be null");
        }
        if (targetPlayerId == null)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "targetPlayerId must not be null");
        }
        // SQLite가 밀리초까지만 저장하므로 미리 밀리초로 맞춘다. 응답의 시각과 다음 조회의 시각이 같아진다.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        ApprovalRequest request = ApprovalRequest.create(operatorId, type, targetPlayerId, newStatus, gemsDelta, now);

        Player target = playerRepository.findById(targetPlayerId)
                .map(PlayerEntity::toDomain)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Player not found: id=" + targetPlayerId));
        checkMeaningful(request, target, now);

        ApprovalRequest saved = approvalRepository.save(ApprovalRequestEntity.from(request)).toDomain();
        return toView(saved);
    }

    private static void checkMeaningful(ApprovalRequest request, Player target, Instant now)
    {
        switch (request.type())
        {
            case STATUS_CHANGE ->
            {
                if (request.newStatus() == target.status())
                {
                    throw new DomainException(ErrorCode.CONFLICT, "Player already has status " + target.status());
                }
            }
            // 적용해 보고 버리는 방식으로 음수나 범위 초과를 같은 규칙(Player)으로 검사한다.
            case GEMS_ADJUST -> target.withGemsAdjusted(request.gemsDelta(), now);
        }
    }

    /** 요청에 요청자와 처리자의 로그인 ID를 붙인다. 운영자는 필요한 만큼만 한 번에 읽는다. */
    ApprovalView toView(ApprovalRequest request)
    {
        var ids = new HashSet<Long>();
        ids.add(request.requestedBy());
        if (request.decidedBy() != null)
        {
            ids.add(request.decidedBy());
        }
        Map<Long, String> loginIds = operatorRepository.findAllById(ids).stream()
                .map(OperatorEntity::toDomain)
                .collect(Collectors.toMap(Operator::id, Operator::loginId));
        return new ApprovalView(request, loginIds.get(request.requestedBy()),
                request.decidedBy() == null ? null : loginIds.get(request.decidedBy()));
    }
}
