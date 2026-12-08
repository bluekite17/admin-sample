package com.example.admin.domain.model;

import java.time.Instant;

/**
 * 플레이어 정보 변경 이력 한 건. 변경된 필드마다 한 건씩 기록한다.
 * 식별자는 저장 시점에 DB가 정하므로 도메인 모델에는 두지 않는다.
 *
 * <p>{@code operatorId}는 변경을 한 운영자이다. 닉네임처럼 바로 수정하는 변경은 수정한 운영자이고,
 * 승인을 거치는 변경(상태, 재화)은 변경을 요청한 운영자이다. 승인을 거친 변경에는 승인한 운영자를
 * {@code approvedBy}에 함께 기록하고, 바로 수정한 변경은 null이다.
 */
public record AuditLogEntry(
        long operatorId,
        long targetPlayerId,
        Instant changedAt,
        String field,
        String beforeValue,
        String afterValue,
        Long approvedBy)
{
    public AuditLogEntry
    {
        Preconditions.positive(operatorId, "operatorId");
        Preconditions.positive(targetPlayerId, "targetPlayerId");
        Preconditions.notNull(changedAt, "changedAt");
        Preconditions.notBlank(field, "field");
        Preconditions.notNull(beforeValue, "beforeValue");
        Preconditions.notNull(afterValue, "afterValue");
        if (approvedBy != null)
        {
            Preconditions.positive(approvedBy, "approvedBy");
        }
    }

    /** 승인 없이 바로 한 변경(승인자 없음). */
    public AuditLogEntry(
            long operatorId, long targetPlayerId, Instant changedAt, String field, String beforeValue, String afterValue)
    {
        this(operatorId, targetPlayerId, changedAt, field, beforeValue, afterValue, null);
    }
}
