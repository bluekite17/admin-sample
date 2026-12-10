package com.example.admin.persistence;

import com.example.admin.domain.model.AuditLogEntry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * audit_logs 테이블과 매핑되는 JPA 엔티티. 도메인 모델에는 ID가 없으므로 번호는 저장할 때 DB가 붙인다.
 */
@Entity
@Table(name = "audit_logs", indexes = {
        // 한 플레이어의 이력을 최근 순으로 읽는 조회(AuditLogRepository.findByTargetPlayerId)에 맞춘다.
        @Index(name = "idx_audit_logs_target_player_changed_at", columnList = "target_player_id, changed_at"),
        // 전체 이력 검색(AuditLogRepository.search)에 맞춘다. 운영자별 최근 순과, 기간만 준 최근 순이다.
        // 플레이어나 변경 항목으로 거르는 조건은 이 둘로 범위를 좁힌 뒤 확인하므로 따로 인덱스를 두지 않는다.
        @Index(name = "idx_audit_logs_operator_changed_at", columnList = "operator_id, changed_at"),
        @Index(name = "idx_audit_logs_changed_at", columnList = "changed_at")
})
public class AuditLogEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 운영자와 플레이어는 외래 키(FK) 없이 번호로만 가리킨다. 정합성은 DB가 아니라 코드가 지킨다(README 6절).
    // 운영자 번호는 인증된 토큰에서 오고, 플레이어는 서비스가 있는지 확인하고 쓴다. 컬럼 이름을 직접 적은 것은
    // 인덱스(@Table)가 이 이름으로 컬럼을 찾기 때문이다.
    @Column(name = "operator_id", nullable = false)
    private long operatorId;

    @Column(name = "target_player_id", nullable = false)
    private long targetPlayerId;

    // 승인을 거친 변경에서만 값이 있다. 바로 수정한 변경은 비어 있다.
    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "changed_at", nullable = false)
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
