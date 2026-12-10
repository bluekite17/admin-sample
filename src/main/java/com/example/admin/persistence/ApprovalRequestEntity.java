package com.example.admin.persistence;

import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.PlayerStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * approval_requests 테이블과 매핑되는 JPA 엔티티. 규칙 검증은 도메인 모델 {@link ApprovalRequest}가 맡고,
 * 이 클래스는 저장과 변환만 한다.
 *
 * <p>번호는 저장할 때 DB가 정한다. 새 요청은 {@link #from}으로 만들어 저장하고, 승인, 거절, 취소는 새 행을 만들지 않고
 * 읽어 온 행에 {@link #updateFrom}으로 상태와 처리 정보를 반영한다.
 *
 * <p>같은 요청을 두 운영자가 동시에 처리하면(예: 둘이 동시에 승인) 변경이 두 번 적용될 수 있다. 이를 막으려고
 * 낙관적 잠금(버전 번호)을 쓴다. 저장할 때 읽어 온 뒤로 누가 먼저 바꿨다면 버전이 달라 저장이 실패하고,
 * 먼저 처리한 쪽만 반영된다. 실패는 API에서 409로 응답한다.
 *
 * <p>상태(요청 상태와 새 플레이어 상태)는 플레이어 테이블과 같게 enum 선언 순서(ordinal)의 숫자로 저장한다.
 * 저장된 데이터의 뜻이 달라지므로 {@link ApprovalStatus}와 {@link PlayerStatus}의 값을 중간에 끼워 넣거나
 * 순서를 바꾸지 않고, 새 값은 맨 뒤에 추가한다. 요청 종류는 순서와 무관한 코드로 저장한다
 * ({@link com.example.admin.domain.model.ApprovalType}에서 수정 대상 컨텐츠별로 100 단위 구간을 나눈다).
 */
@Entity
@Table(name = "approval_requests", indexes = {
        // 상태로 거르고 최근 순으로 읽는 목록 조회(ApprovalService.getApprovals)에 맞춘다.
        @Index(name = "idx_approval_requests_status_requested_at", columnList = "status, requested_at")
})
public class ApprovalRequestEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 컬럼 타입을 integer가 아닌 int로 적는 데에는 이유가 있다. 이 프로젝트의 SQLite 방언은 자동 번호(id) 컬럼이 있는
    // 테이블에 integer 타입 컬럼이 하나라도 더 있으면 id 컬럼의 타입을 빠뜨린 채 테이블을 만든다(번호가 붙지 않는다).
    // int는 SQLite에서 integer와 같은 정수로 저장된다. SchemaTest가 id 컬럼이 integer로 만들어지는지 확인한다.
    @Convert(converter = ApprovalTypeConverter.class)
    @Column(nullable = false, columnDefinition = "int")
    private ApprovalType type;

    // 운영자와 플레이어는 외래 키(FK) 없이 번호로만 가리킨다. 정합성은 DB가 아니라 코드가 지킨다(README 6절).
    // 운영자 번호는 인증된 토큰에서 오고, 플레이어는 서비스가 있는지 확인하고 쓴다. 컬럼 이름을 직접 적은 것은
    // 인덱스(@Table)가 이 이름으로 컬럼을 찾기 때문이다.
    @Column(name = "target_player_id", nullable = false)
    private long targetPlayerId;

    @Column(name = "requested_by", nullable = false)
    private long requestedBy;

    // 종류가 STATUS_CHANGE일 때만 값이 있다. 숫자로 저장한다(위 설명 참고).
    @Enumerated(EnumType.ORDINAL)
    private PlayerStatus newStatus;

    // 종류가 GEMS_ADJUST일 때만 값이 있다.
    private Long gemsDelta;

    @Enumerated(EnumType.ORDINAL)
    @Column(name = "status", nullable = false)
    private ApprovalStatus status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    // 처리 전(PENDING)에는 비어 있다.
    @Column(name = "decided_by")
    private Long decidedBy;

    private Instant decidedAt;

    // 거절 사유. 도메인에서 200자로 제한하며, 글자가 4바이트일 수 있어 길이를 넉넉히 둔다.
    @Column(length = 800)
    private String reason;

    // 낙관적 잠금용 버전. 행을 바꿀 때마다 1씩 늘어난다.
    @Version
    private long version;

    protected ApprovalRequestEntity()
    {
    }

    public static ApprovalRequestEntity from(ApprovalRequest request)
    {
        ApprovalRequestEntity entity = new ApprovalRequestEntity();
        entity.id = request.id();
        entity.type = request.type();
        entity.targetPlayerId = request.targetPlayerId();
        entity.requestedBy = request.requestedBy();
        entity.newStatus = request.newStatus();
        entity.gemsDelta = request.gemsDelta();
        entity.status = request.status();
        entity.requestedAt = request.requestedAt();
        entity.decidedBy = request.decidedBy();
        entity.decidedAt = request.decidedAt();
        entity.reason = request.reason();
        return entity;
    }

    /**
     * 처리 결과(상태, 처리한 운영자와 시각, 사유)를 이 행에 반영한다. 요청 내용(종류, 대상, 요청자, 변경 내용,
     * 요청 시각)은 한번 만들어지면 바뀌지 않으므로 건드리지 않는다.
     */
    public void updateFrom(ApprovalRequest request)
    {
        this.status = request.status();
        this.decidedBy = request.decidedBy();
        this.decidedAt = request.decidedAt();
        this.reason = request.reason();
    }

    public ApprovalRequest toDomain()
    {
        return new ApprovalRequest(id, type, targetPlayerId, requestedBy, newStatus, gemsDelta,
                status, requestedAt, decidedBy, decidedAt, reason);
    }

    public Long getId()
    {
        return id;
    }
}
