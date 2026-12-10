package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.ApprovalRequestEntity;
import com.example.admin.persistence.ApprovalRequestRepository;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 승인과 적용이 한 트랜잭션으로 묶여 있는지 확인한다. 이력 저장이 실패하면 요청의 승인과 플레이어 변경이
 * 함께 취소되어야 한다. 서비스의 롤백을 보려고 테스트 메서드를 트랜잭션으로 감싸지 않는다
 * (PlayerUpdateRollbackTest와 같은 이유).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/approve-rollback-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
class ApprovalApproveRollbackTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant REQUESTED = Instant.parse("2026-11-01T00:00:00Z");

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private ApprovalRequestRepository approvalRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @MockitoSpyBean
    private AuditLogRepository auditLogRepository;

    private long requestId;

    @BeforeEach
    void setUp()
    {
        reset(auditLogRepository);
        // 이력과 요청을 먼저 지우고, 운영자와 플레이어를 나중에 지운다.
        approvalRepository.deleteAllInBatch();
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(new Operator(3, "operator01", "hash", OperatorLevel.OPERATOR)));
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        playerRepository.save(PlayerEntity.from(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 100, CREATED, CREATED)));
        requestId = approvalRepository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, -40, REQUESTED))).getId();
    }

    private Player player()
    {
        return playerRepository.findById(7L).orElseThrow().toDomain();
    }

    private ApprovalRequest request()
    {
        return approvalRepository.findById(requestId).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("기준: 이력 저장이 실패하지 않으면 요청, 플레이어, 이력이 모두 반영된다")
    void everythingIsSavedWhenNothingFails()
    {
        approvalService.approve(4, requestId);

        assertThat(request().status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(player().gems()).isEqualTo(60);
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("이력 저장이 실패하면 승인과 플레이어 변경도 함께 취소된다")
    void approvalAndPlayerChangeAreRolledBack()
    {
        Player before = player();
        doThrow(new DataIntegrityViolationException("simulated audit failure"))
                .when(auditLogRepository).save(any(AuditLogEntity.class));

        assertThatThrownBy(() -> approvalService.approve(4, requestId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 요청은 PENDING 그대로이고, 처리 정보도 없고, 플레이어와 이력도 바뀌지 않는다.
        ApprovalRequest request = request();
        assertThat(request.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(request.decidedBy()).isNull();
        assertThat(request.decidedAt()).isNull();
        assertThat(player()).isEqualTo(before);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("실패한 뒤에도 같은 요청을 다시 승인하면 정상적으로 처리된다")
    void canRetryAfterFailure()
    {
        doThrow(new DataIntegrityViolationException("simulated audit failure"))
                .when(auditLogRepository).save(any(AuditLogEntity.class));
        assertThatThrownBy(() -> approvalService.approve(4, requestId))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(auditLogRepository);
        approvalService.approve(4, requestId);

        assertThat(request().status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(player().gems()).isEqualTo(60);
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }
}
