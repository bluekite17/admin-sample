package com.example.admin.domain.model;

import java.time.Instant;

/**
 * 플레이어 정보 변경 이력 한 건. 변경된 필드마다 한 건씩 기록한다.
 * 식별자는 저장 시점에 DB가 정하므로 도메인 모델에는 두지 않는다.
 */
public record AuditLogEntry(
        long operatorId,
        long targetPlayerId,
        Instant changedAt,
        String field,
        String beforeValue,
        String afterValue)
{
    public AuditLogEntry
    {
        Preconditions.positive(operatorId, "operatorId");
        Preconditions.positive(targetPlayerId, "targetPlayerId");
        Preconditions.notNull(changedAt, "changedAt");
        Preconditions.notBlank(field, "field");
        Preconditions.notNull(beforeValue, "beforeValue");
        Preconditions.notNull(afterValue, "afterValue");
    }
}
