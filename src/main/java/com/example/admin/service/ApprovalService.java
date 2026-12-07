package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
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
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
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
    // 최근 요청이 먼저 나오게 하고, 같은 시각이면 나중에 만들어진 것이 먼저 나오게 번호로 순서를 고정한다.
    // 정렬이 흔들리면 페이지를 넘길 때 같은 요청이 겹쳐 보이거나 빠질 수 있다.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("requestedAt"), Sort.Order.desc("id"));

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

    /**
     * 승인 요청 목록을 최근 순으로 돌려준다. 상태를 주면 그 상태의 요청만 나오고, 없으면 전체이다.
     * 결과가 없어도 오류가 아니라 빈 페이지이다. 요청한 사람과 상관없이 모든 요청이 나온다(APPROVAL_READ 그룹).
     *
     * @param status 거를 상태. null이면 전체
     * @param page 0부터 시작하는 페이지 번호
     */
    @Transactional(readOnly = true)
    public Page<ApprovalView> getApprovals(ApprovalStatus status, int page, int size)
    {
        var pageable = PageRules.pageable(page, size, NEWEST_FIRST);
        Page<ApprovalRequestEntity> found = status == null
                ? approvalRepository.findAll(pageable)
                : approvalRepository.findByStatus(status, pageable);
        List<ApprovalView> views = toViews(found.getContent().stream().map(ApprovalRequestEntity::toDomain).toList());
        return new PageImpl<>(views, found.getPageable(), found.getTotalElements());
    }

    /** 승인 요청 한 건. ID가 1 미만이면 INVALID_INPUT, 없으면 NOT_FOUND이다. */
    @Transactional(readOnly = true)
    public ApprovalView getApproval(long approvalId)
    {
        return toView(load(approvalId));
    }

    private ApprovalRequest load(long approvalId)
    {
        // ID는 1 이상으로만 만들어진다. 0이나 음수는 "없는 대상"이 아니라 잘못된 입력이다.
        if (approvalId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "approvalId must be 1 or greater");
        }
        return approvalRepository.findById(approvalId)
                .map(ApprovalRequestEntity::toDomain)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Approval request not found: id=" + approvalId));
    }

    private ApprovalView toView(ApprovalRequest request)
    {
        return toViews(List.of(request)).get(0);
    }

    /**
     * 요청에 요청자와 처리자의 로그인 ID를 붙인다. 목록에 나온 운영자를 모아 한 번에 읽는다
     * (요청마다 따로 읽지 않는다).
     */
    private List<ApprovalView> toViews(List<ApprovalRequest> requests)
    {
        var ids = new HashSet<Long>();
        for (ApprovalRequest request : requests)
        {
            ids.add(request.requestedBy());
            if (request.decidedBy() != null)
            {
                ids.add(request.decidedBy());
            }
        }
        Map<Long, String> loginIds = operatorRepository.findAllById(ids).stream()
                .map(OperatorEntity::toDomain)
                .collect(Collectors.toMap(Operator::id, Operator::loginId));
        return requests.stream()
                .map(request -> new ApprovalView(request, loginIds.get(request.requestedBy()),
                        request.decidedBy() == null ? null : loginIds.get(request.decidedBy())))
                .toList();
    }
}
