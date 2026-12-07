package com.example.admin.domain.model;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import java.time.Instant;

/**
 * 승인이 필요한 변경을 요청한 기록과 그 처리 결과. 이 샘플을 위해 설계한 정책이다.
 *
 * <p>요청은 PENDING으로 시작해서 승인(APPROVED), 거절(REJECTED), 취소(CANCELLED) 중 하나로 끝난다.
 * 끝난 요청은 다시 바뀌지 않는다. record는 불변이므로 상태를 바꾸는 메서드는 새 객체를 돌려준다.
 * 이 모델은 "요청이 어떤 상태로 바뀔 수 있는가"만 다루고, 승인된 변경을 플레이어에게 적용하는 일은
 * 서비스가 맡는다.
 *
 * <p>변경 내용은 종류에 따라 한쪽만 채운다.
 * STATUS_CHANGE는 {@code newStatus}만, GEMS_ADJUST는 {@code gemsDelta}(0이 아닌 증감량)만 가진다.
 *
 * @param id 저장하기 전의 새 요청은 null이고, 저장되면 DB가 정한 양수 번호를 가진다.
 * @param requestedBy 요청한 운영자
 * @param decidedBy 승인, 거절, 취소를 한 운영자. 취소는 요청한 본인이다. PENDING이면 null이다.
 * @param decidedAt 위 처리를 한 시각. PENDING이면 null이다.
 * @param reason 거절 사유(선택). REJECTED일 때만 둘 수 있고, 없으면 null이다.
 */
public record ApprovalRequest(
        Long id,
        ApprovalType type,
        long targetPlayerId,
        long requestedBy,
        PlayerStatus newStatus,
        Long gemsDelta,
        ApprovalStatus status,
        Instant requestedAt,
        Long decidedBy,
        Instant decidedAt,
        String reason)
{
    public static final int REASON_MAX_LENGTH = 200;

    public ApprovalRequest
    {
        if (id != null)
        {
            Preconditions.positive(id, "id");
        }
        Preconditions.notNull(type, "type");
        Preconditions.positive(targetPlayerId, "targetPlayerId");
        Preconditions.positive(requestedBy, "requestedBy");
        Preconditions.notNull(status, "status");
        Preconditions.notNull(requestedAt, "requestedAt");
        validateChange(type, newStatus, gemsDelta);
        validateDecision(status, requestedAt, decidedBy, decidedAt);
        reason = validReason(status, reason);
    }

    /**
     * 종류와 변경 내용을 그대로 받아 만드는 새 요청. API 요청 본문처럼 종류가 정해지기 전에 값이 들어올 때 쓴다.
     * 종류에 맞지 않는 변경 내용이면 INVALID_INPUT이다.
     */
    public static ApprovalRequest create(
            long requestedBy, ApprovalType type, long targetPlayerId,
            PlayerStatus newStatus, Long gemsDelta, Instant now)
    {
        return new ApprovalRequest(null, type, targetPlayerId, requestedBy,
                newStatus, gemsDelta, ApprovalStatus.PENDING, now, null, null, null);
    }

    /** 플레이어 상태를 바꿔 달라는 새 요청. */
    public static ApprovalRequest statusChange(
            long requestedBy, long targetPlayerId, PlayerStatus newStatus, Instant now)
    {
        return new ApprovalRequest(null, ApprovalType.STATUS_CHANGE, targetPlayerId, requestedBy,
                newStatus, null, ApprovalStatus.PENDING, now, null, null, null);
    }

    /** 플레이어 재화를 늘리거나(양수) 줄여 달라는(음수) 새 요청. */
    public static ApprovalRequest gemsAdjust(long requestedBy, long targetPlayerId, long gemsDelta, Instant now)
    {
        return new ApprovalRequest(null, ApprovalType.GEMS_ADJUST, targetPlayerId, requestedBy,
                null, gemsDelta, ApprovalStatus.PENDING, now, null, null, null);
    }

    /**
     * 승인한 새 요청을 돌려준다. 이미 끝난 요청이면 CONFLICT이고, 요청한 본인은 승인할 수 없다(CONFLICT).
     * 승인할 수 있는 레벨인지는 권한 검사(SUPERVISOR)에서 이미 걸러지므로 여기서 다시 보지 않는다.
     */
    public ApprovalRequest approve(long operatorId, Instant now)
    {
        requirePending();
        if (operatorId == requestedBy)
        {
            throw new DomainException(ErrorCode.CONFLICT, "The requester cannot approve their own request");
        }
        return decided(ApprovalStatus.APPROVED, operatorId, now, null);
    }

    /** 거절한 새 요청을 돌려준다. 사유는 선택이고, 비어 있으면 없는 것으로 본다. */
    public ApprovalRequest reject(long operatorId, String reason, Instant now)
    {
        requirePending();
        return decided(ApprovalStatus.REJECTED, operatorId, now, reason);
    }

    /**
     * 요청한 본인이 취소한 새 요청을 돌려준다. 다른 운영자가 취소하려고 하면 ACCESS_DENIED이다.
     * 끝난 요청인지보다 본인인지를 먼저 확인해서, 남의 요청이 끝났는지 여부는 알려 주지 않는다.
     */
    public ApprovalRequest cancel(long operatorId, Instant now)
    {
        if (operatorId != requestedBy)
        {
            throw new DomainException(ErrorCode.ACCESS_DENIED, "Only the requester can cancel this request");
        }
        requirePending();
        return decided(ApprovalStatus.CANCELLED, operatorId, now, null);
    }

    private void requirePending()
    {
        if (status != ApprovalStatus.PENDING)
        {
            throw new DomainException(ErrorCode.CONFLICT, "Approval request is already " + status);
        }
    }

    private ApprovalRequest decided(ApprovalStatus newStatusOfRequest, long operatorId, Instant now, String reason)
    {
        return new ApprovalRequest(id, type, targetPlayerId, requestedBy, newStatus, gemsDelta,
                newStatusOfRequest, requestedAt, operatorId, now, reason);
    }

    private static void validateChange(ApprovalType type, PlayerStatus newStatus, Long gemsDelta)
    {
        switch (type)
        {
            case STATUS_CHANGE ->
            {
                Preconditions.notNull(newStatus, "newStatus");
                if (gemsDelta != null)
                {
                    throw invalid("gemsDelta must be null for STATUS_CHANGE");
                }
            }
            case GEMS_ADJUST ->
            {
                Preconditions.notNull(gemsDelta, "gemsDelta");
                if (gemsDelta == 0)
                {
                    throw invalid("gemsDelta must not be zero");
                }
                if (newStatus != null)
                {
                    throw invalid("newStatus must be null for GEMS_ADJUST");
                }
            }
        }
    }

    private static void validateDecision(ApprovalStatus status, Instant requestedAt, Long decidedBy, Instant decidedAt)
    {
        if (status == ApprovalStatus.PENDING)
        {
            if (decidedBy != null || decidedAt != null)
            {
                throw invalid("A pending request must not have decidedBy or decidedAt");
            }
            return;
        }
        Preconditions.notNull(decidedBy, "decidedBy");
        Preconditions.positive(decidedBy, "decidedBy");
        Preconditions.notNull(decidedAt, "decidedAt");
        if (decidedAt.isBefore(requestedAt))
        {
            throw invalid("decidedAt must not be before requestedAt");
        }
    }

    /** 사유는 거절한 요청에만 둘 수 있다. 앞뒤 공백은 떼고, 비면 null로 본다. */
    private static String validReason(ApprovalStatus status, String reason)
    {
        String stripped = reason == null ? null : reason.strip();
        if (stripped == null || stripped.isEmpty())
        {
            return null;
        }
        if (status != ApprovalStatus.REJECTED)
        {
            throw invalid("reason is allowed only for a rejected request");
        }
        if (stripped.codePointCount(0, stripped.length()) > REASON_MAX_LENGTH)
        {
            throw invalid("reason must be at most " + REASON_MAX_LENGTH + " characters");
        }
        return stripped;
    }

    private static DomainException invalid(String message)
    {
        return new DomainException(ErrorCode.INVALID_INPUT, message);
    }
}
