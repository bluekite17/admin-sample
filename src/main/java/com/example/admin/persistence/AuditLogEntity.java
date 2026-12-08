package com.example.admin.persistence;

import com.example.admin.domain.model.AuditLogEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * audit_logs 테이블과 매핑되는 JPA 엔티티. 도메인 모델에는 ID가 없으므로 번호는 저장할 때 DB가 붙인다.
 */
@Entity
@Table(name = "audit_logs")
public class AuditLogEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private long operatorId;

    @Column(nullable = false)
    private long targetPlayerId;

    // 승인을 거친 변경에서만 값이 있다. 바로 수정한 변경은 비어 있다.
    private Long approvedBy;

    @Column(nullable = false)
    private Instant changedAt;

    @Column(name = "field_name", nullable = false, length = 50)
    private String field;

    @Column(nullable = false, length = 500)
    private String beforeValue;

    @Column(nullable = false, length = 500)
    private String afterValue;

    protected AuditLogEntity()
    {
    }

    public static AuditLogEntity from(AuditLogEntry entry)
    {
        AuditLogEntity entity = new AuditLogEntity();
        entity.operatorId = entry.operatorId();
        entity.approvedBy = entry.approvedBy();
        entity.targetPlayerId = entry.targetPlayerId();
        entity.changedAt = entry.changedAt();
        entity.field = entry.field();
        entity.beforeValue = entry.beforeValue();
        entity.afterValue = entry.afterValue();
        return entity;
    }

    public AuditLogEntry toDomain()
    {
        return new AuditLogEntry(operatorId, targetPlayerId, changedAt, field, beforeValue, afterValue, approvedBy);
    }

    public Long getId()
    {
        return id;
    }
}
