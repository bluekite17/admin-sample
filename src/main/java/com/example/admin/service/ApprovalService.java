package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.persistence.ApprovalRequestEntity;
import com.example.admin.persistence.ApprovalRequestRepository;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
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
    private final AuditLogRepository auditLogRepository;
    private final OperatorRepository operatorRepository;
    private final Clock clock;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository, PlayerRepository playerRepository,
            AuditLogRepository auditLogRepository, OperatorRepository operatorRepository, Clock clock)
    {
        this.approvalRepository = approvalRepository;
        this.playerRepository = playerRepository;
        this.auditLogRepository = auditLogRepository;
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

    /**
     * 승인 요청을 승인하고, 요청한 변경을 플레이어에 적용한다. 요청의 상태 변경, 플레이어 변경, 변경 이력 저장은
     * 이 메서드의 트랜잭션 하나로 묶여서, 어느 하나라도 실패하면 모두 되돌려진다
     * (이력 없이 바뀐 플레이어나, 적용되지 않았는데 승인된 요청이 남지 않는다).
     *
     * <p>검사 순서는 요청 ID 형식(400), 요청 존재(404), 요청 상태와 요청자 본인 여부(409), 대상 플레이어 존재(404),
     * 지금 플레이어 상태에서 적용할 수 있는지(409)이다. 요청한 뒤에 플레이어가 바뀌었을 수 있어서(이미 그 상태이거나
     * 재화가 모자란 경우) 적용할 때 다시 확인하고, 적용할 수 없으면 요청은 PENDING으로 남겨 둔다.
     *
     * <p>변경 이력에는 변경을 요청한 운영자와 승인한 운영자를 함께 기록한다. 이력의 시각은 요청의 처리 시각과 같다.
     * 같은 요청을 동시에 처리하거나, 같은 플레이어를 다른 요청이 동시에 바꾸면(다른 승인, 닉네임 수정)
     * 낙관적 잠금으로 먼저 끝낸 쪽만 반영되고 나머지는 409로 실패한다.
     *
     * @param operatorId 승인하는 운영자. 토큰으로 확인된 로그인 사용자이다.
     */
    @Transactional
    public ApprovalView approve(long operatorId, long approvalId)
    {
        ApprovalRequestEntity entity = loadEntity(approvalId);
        ApprovalRequest request = entity.toDomain();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);

        ApprovalRequest approved = request.approve(operatorId, now);
        PlayerEntity playerEntity = playerRepository.findById(request.targetPlayerId())
                .orElseThrow(() -> new DomainException(
                        ErrorCode.NOT_FOUND, "Player not found: id=" + request.targetPlayerId()));
        Player before = playerEntity.toDomain();
        Player after = applyChange(request, before, now);
        // 이력 항목을 먼저 만든다. 값이 잘못되었다면 아무것도 저장하기 전에 여기서 실패한다.
        AuditLogEntry auditEntry = auditEntryOf(request, before, after, operatorId, now);

        // 요청의 상태 변경을 가장 먼저 내보낸다. 같은 요청을 다른 운영자가 먼저 처리했다면 여기서 실패해서
        // 플레이어를 건드리기 전에 끝난다.
        entity.updateFrom(approved);
        approvalRepository.saveAndFlush(entity);
        // 읽어 온 플레이어에 반영해서 저장한다. 읽은 뒤 다른 요청(다른 승인이나 닉네임 수정)이 먼저 바꿨다면
        // 버전이 달라 여기서 실패하고, 위의 요청 처리와 함께 모두 되돌려진다(재화 증감이 서로 덮어쓰지 않는다).
        playerEntity.updateFrom(after);
        playerRepository.saveAndFlush(playerEntity);
        auditLogRepository.save(AuditLogEntity.from(auditEntry));
        return toView(approved);
    }

    /**
     * 승인 요청을 거절한다. 플레이어는 바뀌지 않고 변경 이력도 남지 않는다(변경이 일어나지 않았기 때문이다).
     * 사유는 선택이고, 비어 있으면 없는 것으로 본다. 이미 처리된 요청은 CONFLICT이다.
     * 검사 순서는 요청 ID 형식(400), 요청 존재(404), 요청 상태(409), 사유 규칙(400)이다.
     * 같은 요청을 동시에 처리하면 낙관적 잠금으로 먼저 끝낸 쪽만 반영되고 나머지는 409로 실패한다.
     *
     * @param operatorId 거절하는 운영자. 토큰으로 확인된 로그인 사용자이다.
     * @param reason 거절 사유(선택, 200자 이내)
     */
    @Transactional
    public ApprovalView reject(long operatorId, long approvalId, String reason)
    {
        ApprovalRequestEntity entity = loadEntity(approvalId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return decide(entity, entity.toDomain().reject(operatorId, reason, now));
    }

    /**
     * 승인 요청을 취소한다. 요청한 본인만 할 수 있고(다른 운영자는 ACCESS_DENIED), 처리 전(PENDING)의 요청만
     * 취소할 수 있다(이미 처리된 요청은 CONFLICT). 플레이어는 바뀌지 않고 변경 이력도 남지 않는다.
     * 남의 요청이 이미 끝났는지는 알려 주지 않도록 본인 여부를 먼저 확인한다.
     *
     * @param operatorId 취소하는 운영자. 토큰으로 확인된 로그인 사용자이다.
     */
    @Transactional
    public ApprovalView cancel(long operatorId, long approvalId)
    {
        ApprovalRequestEntity entity = loadEntity(approvalId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return decide(entity, entity.toDomain().cancel(operatorId, now));
    }

    /** 처리 결과를 저장한다. 바로 내보내서, 같은 요청을 다른 운영자가 먼저 처리했다면 여기서 실패한다. */
    private ApprovalView decide(ApprovalRequestEntity entity, ApprovalRequest decided)
    {
        entity.updateFrom(decided);
        approvalRepository.saveAndFlush(entity);
        return toView(decided);
    }

    /** 승인된 변경을 적용한 플레이어. 지금 상태에서 적용할 수 없으면 CONFLICT이다. */
    private static Player applyChange(ApprovalRequest request, Player target, Instant now)
    {
        return switch (request.type())
        {
            case STATUS_CHANGE ->
            {
                if (request.newStatus() == target.status())
                {
                    throw new DomainException(ErrorCode.CONFLICT, "Player already has status " + target.status());
                }
                yield target.withStatus(request.newStatus(), now);
            }
            case GEMS_ADJUST ->
            {
                try
                {
                    yield target.withGemsAdjusted(request.gemsDelta(), now);
                }
                catch (DomainException e)
                {
                    // 요청이 잘못된 것이 아니라 요청한 뒤에 잔액이 달라진 것이므로 입력 오류가 아니라 충돌이다.
                    throw new DomainException(ErrorCode.CONFLICT,
                            "The player's gems changed since the request: " + e.getMessage());
                }
            }
        };
    }

    private static AuditLogEntry auditEntryOf(
            ApprovalRequest request, Player before, Player after, long approverId, Instant now)
    {
        return switch (request.type())
        {
            case STATUS_CHANGE -> new AuditLogEntry(request.requestedBy(), request.targetPlayerId(), now,
                    PlayerService.FIELD_STATUS, before.status().name(), after.status().name(), approverId);
            case GEMS_ADJUST -> new AuditLogEntry(request.requestedBy(), request.targetPlayerId(), now,
                    PlayerService.FIELD_GEMS, String.valueOf(before.gems()), String.valueOf(after.gems()), approverId);
        };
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
        return loadEntity(approvalId).toDomain();
    }

    private ApprovalRequestEntity loadEntity(long approvalId)
    {
        // ID는 1 이상으로만 만들어진다. 0이나 음수는 "없는 대상"이 아니라 잘못된 입력이다.
        if (approvalId < 1)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "approvalId must be 1 or greater");
        }
        return approvalRepository.findById(approvalId)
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
