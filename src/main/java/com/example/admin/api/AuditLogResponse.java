package com.example.admin.api;

import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.service.AuditLogView;
import java.time.Instant;

/**
 * 변경 이력 한 건의 응답. 이력 한 건만 따로 떼어 봐도 어느 플레이어의 것인지 알 수 있도록 대상 플레이어 ID를 싣는다.
 * 수정한 사람은 운영자 ID와 로그인 ID로 알린다. 이름이나 레벨 같은 다른 운영자 정보는 싣지 않는다.
 * 로그인 ID는 그 운영자가 지금은 없으면 null이다.
 */
public record AuditLogResponse(
        long targetPlayerId,
        long operatorId,
        String operatorLoginId,
        String field,
        String beforeValue,
        String afterValue,
        Instant changedAt)
{
    public static AuditLogResponse from(AuditLogView view)
    {
        AuditLogEntry entry = view.entry();
        return new AuditLogResponse(
                entry.targetPlayerId(), entry.operatorId(), view.operatorLoginId(), entry.field(), entry.beforeValue(), entry.afterValue(), entry.changedAt());
    }
}
