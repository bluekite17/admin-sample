package com.example.admin.api;

import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.service.ApprovalView;
import java.time.Instant;

/**
 * 승인 요청 응답. 요청한 운영자와 처리한 운영자는 운영자 ID와 로그인 ID로 알린다(변경 이력 응답과 같은 방식).
 * 로그인 ID는 그 운영자가 지금은 없으면 null이다. 처리 전의 요청은 처리 관련 값이 모두 null이다.
 * 종류에 해당하지 않는 변경 내용(newStatus 또는 gemsDelta)도 null이다.
 */
public record ApprovalResponse(
        long id,
        ApprovalType type,
        long targetPlayerId,
        PlayerStatus newStatus,
        Long gemsDelta,
        ApprovalStatus status,
        long requestedBy,
        String requestedByLoginId,
        Instant requestedAt,
        Long decidedBy,
        String decidedByLoginId,
        Instant decidedAt,
        String reason)
{
    public static ApprovalResponse from(ApprovalView view)
    {
        ApprovalRequest request = view.request();
        return new ApprovalResponse(
                request.id(), request.type(), request.targetPlayerId(), request.newStatus(), request.gemsDelta(),
                request.status(), request.requestedBy(), view.requestedByLoginId(), request.requestedAt(),
                request.decidedBy(), view.decidedByLoginId(), request.decidedAt(), request.reason());
    }
}
