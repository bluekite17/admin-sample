package com.example.admin.service;

import static com.example.admin.domain.DomainAssertions.assertDomainError;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.ApprovalRequestEntity;
import com.example.admin.persistence.ApprovalRequestRepository;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/approval-service-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ApprovalService.class, FixedClockConfig.class})
class ApprovalServiceTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    // 플레이어 ID(7)와 구별되는 값으로 둔다.
    private static final long OPERATOR_ID = 3;

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private ApprovalRequestRepository approvalRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp()
    {
        approvalRepository.deleteAllInBatch();
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(new Operator(OPERATOR_ID, "operator01", "hash", OperatorLevel.OPERATOR)));
        playerRepository.save(PlayerEntity.from(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 100, CREATED, CREATED)));
    }

    private Player storedPlayer()
    {
        entityManager.flush();
        entityManager.clear();
        return playerRepository.findById(7L).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("상태 변경 요청은 PENDING으로 저장되고 요청한 운영자의 로그인 ID가 붙는다")
    void requestsStatusChange()
    {
        ApprovalView view = approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null);

        ApprovalRequest request = view.request();
        assertThat(request.id()).isNotNull().isPositive();
        assertThat(request.type()).isEqualTo(ApprovalType.STATUS_CHANGE);
        assertThat(request.status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(request.targetPlayerId()).isEqualTo(7);
        assertThat(request.requestedBy()).isEqualTo(OPERATOR_ID);
        assertThat(request.newStatus()).isEqualTo(PlayerStatus.LOCKED);
        // 서비스가 밀리초로 맞춰 저장한 시각이다.
        assertThat(request.requestedAt()).isEqualTo(FixedClockConfig.NOW);
        assertThat(view.requestedByLoginId()).isEqualTo("operator01");
        assertThat(view.decidedByLoginId()).isNull();
        assertThat(approvalRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("요청만으로는 플레이어가 바뀌지 않고 변경 이력도 남지 않는다")
    void requestDoesNotChangeThePlayer()
    {
        Player before = storedPlayer();

        approvalService.requestApproval(OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null);
        approvalService.requestApproval(OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, -50L);

        assertThat(storedPlayer()).isEqualTo(before);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("재화 증감 요청도 저장된다")
    void requestsGemsAdjust()
    {
        ApprovalView view = approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, -100L);

        assertThat(view.request().gemsDelta()).isEqualTo(-100L);
        assertThat(view.request().newStatus()).isNull();
        // 잔액 100에서 정확히 0까지 줄이는 요청은 허용한다.
        assertThat(approvalRepository.findById(view.request().id())).isPresent();
    }

    @Test
    @DisplayName("저장된 요청을 다시 읽으면 응답과 같다")
    void savedRequestMatchesResult()
    {
        ApprovalRequest returned = approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, 30L).request();
        entityManager.flush();
        entityManager.clear();

        ApprovalRequest stored = approvalRepository.findById(returned.id()).map(ApprovalRequestEntity::toDomain)
                .orElseThrow();

        assertThat(stored).isEqualTo(returned);
    }

    @Test
    @DisplayName("요청한 운영자가 지금은 없으면 로그인 ID는 null이다")
    void missingOperatorHasNullLoginId()
    {
        ApprovalView view = approvalService.requestApproval(
                99, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null);

        assertThat(view.request().requestedBy()).isEqualTo(99);
        assertThat(view.requestedByLoginId()).isNull();
    }

    @Test
    @DisplayName("같은 플레이어에 같은 종류의 요청이 이미 있어도 막지 않는다")
    void duplicatePendingRequestsAreAllowed()
    {
        Long first = approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null).request().id();
        Long second = approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, null).request().id();

        assertThat(first).isNotEqualTo(second);
        assertThat(approvalRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("없는 플레이어는 404 NOT_FOUND이고 아무것도 저장하지 않는다")
    void unknownPlayer()
    {
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 999L, PlayerStatus.LOCKED, null));
        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("이미 그 상태이면 409 CONFLICT이다")
    void sameStatusIsConflict()
    {
        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.ACTIVE, null));
        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("재화가 음수가 되거나 범위를 넘는 증감은 400이다")
    void invalidGemsAdjust()
    {
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, -101L));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, Long.MAX_VALUE));
        assertThat(approvalRepository.count()).isZero();
    }

    @Test
    @DisplayName("형식이 틀린 요청은 400이고, 플레이어가 없는 경우보다 먼저 검사한다")
    void invalidShape()
    {
        // 종류가 없거나 대상이 없음
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, null, 7L, PlayerStatus.LOCKED, null));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, null, PlayerStatus.LOCKED, null));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 0L, PlayerStatus.LOCKED, null));
        // 종류에 맞지 않는 변경 내용
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, null, null));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.STATUS_CHANGE, 7L, PlayerStatus.LOCKED, 10L));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, null));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, null, 0L));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 7L, PlayerStatus.LOCKED, 10L));
        // 형식이 틀리면 없는 플레이어여도 404가 아니라 400이다.
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.requestApproval(
                OPERATOR_ID, ApprovalType.GEMS_ADJUST, 999L, null, 0L));
        assertThat(approvalRepository.count()).isZero();
    }
}
