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
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;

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
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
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

    // ---- 조회 ----

    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00.000Z");

    /** 요청 시각을 정해 저장하고 저장된 요청(번호 포함)을 돌려준다. */
    private ApprovalRequest saved(ApprovalRequest request)
    {
        return approvalRepository.saveAndFlush(ApprovalRequestEntity.from(request)).toDomain();
    }

    private static ApprovalRequest gemsAt(Instant at, long delta)
    {
        return ApprovalRequest.gemsAdjust(OPERATOR_ID, 7, delta, at);
    }

    @Test
    @DisplayName("목록은 최근 요청이 먼저 나온다")
    void listIsNewestFirst()
    {
        saved(gemsAt(T0.plusSeconds(10), 1));
        saved(gemsAt(T0.plusSeconds(30), 3));
        saved(gemsAt(T0.plusSeconds(20), 2));

        Page<ApprovalView> result = approvalService.getApprovals(null, 0, 20);

        assertThat(result.getContent()).extracting(view -> view.request().gemsDelta()).containsExactly(3L, 2L, 1L);
        assertThat(result.getTotalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("요청 시각이 같으면 나중에 만들어진 요청이 먼저 나온다")
    void sameTimeKeepsNewestIdFirst()
    {
        saved(gemsAt(T0, 1));
        saved(gemsAt(T0, 2));
        saved(gemsAt(T0, 3));

        assertThat(approvalService.getApprovals(null, 0, 20).getContent())
                .extracting(view -> view.request().gemsDelta()).containsExactly(3L, 2L, 1L);
    }

    @Test
    @DisplayName("상태를 주면 그 상태의 요청만 나오고, 주지 않으면 모두 나온다")
    void filtersByStatus()
    {
        saved(gemsAt(T0, 1));
        saved(gemsAt(T0.plusSeconds(1), 2).approve(4, T0.plusSeconds(5)));
        saved(gemsAt(T0.plusSeconds(2), 3).reject(4, "no", T0.plusSeconds(6)));
        saved(gemsAt(T0.plusSeconds(3), 4).cancel(OPERATOR_ID, T0.plusSeconds(7)));
        saved(gemsAt(T0.plusSeconds(4), 5));

        assertThat(approvalService.getApprovals(ApprovalStatus.PENDING, 0, 20).getContent())
                .extracting(view -> view.request().gemsDelta()).containsExactly(5L, 1L);
        assertThat(approvalService.getApprovals(ApprovalStatus.APPROVED, 0, 20).getContent())
                .extracting(view -> view.request().gemsDelta()).containsExactly(2L);
        assertThat(approvalService.getApprovals(ApprovalStatus.REJECTED, 0, 20).getContent())
                .extracting(view -> view.request().gemsDelta()).containsExactly(3L);
        assertThat(approvalService.getApprovals(ApprovalStatus.CANCELLED, 0, 20).getContent())
                .extracting(view -> view.request().gemsDelta()).containsExactly(4L);
        assertThat(approvalService.getApprovals(null, 0, 20).getTotalElements()).isEqualTo(5);
    }

    @Test
    @DisplayName("페이지로 나누면 순서가 이어지고 겹치거나 빠지는 것이 없다")
    void paging()
    {
        for (int i = 1; i <= 5; i++)
        {
            saved(gemsAt(T0.plusSeconds(i), i));
        }

        Page<ApprovalView> first = approvalService.getApprovals(null, 0, 2);
        Page<ApprovalView> second = approvalService.getApprovals(null, 1, 2);
        Page<ApprovalView> third = approvalService.getApprovals(null, 2, 2);

        assertThat(first.getTotalPages()).isEqualTo(3);
        assertThat(List.of(first, second, third).stream().flatMap(page -> page.getContent().stream())
                .map(view -> view.request().gemsDelta()).toList()).containsExactly(5L, 4L, 3L, 2L, 1L);
    }

    @Test
    @DisplayName("요청이 없거나 범위를 넘는 페이지는 오류가 아니라 빈 목록이다")
    void emptyPages()
    {
        assertThat(approvalService.getApprovals(null, 0, 20).getContent()).isEmpty();
        assertThat(approvalService.getApprovals(null, 0, 20).getTotalPages()).isZero();

        saved(gemsAt(T0, 1));
        assertThat(approvalService.getApprovals(null, 5, 20).getContent()).isEmpty();
        assertThat(approvalService.getApprovals(ApprovalStatus.APPROVED, 0, 20).getContent()).isEmpty();
    }

    @Test
    @DisplayName("잘못된 페이지 값은 400이다")
    void invalidPaging()
    {
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.getApprovals(null, -1, 20));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.getApprovals(null, 0, 0));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.getApprovals(null, 0, 101));
    }

    @Test
    @DisplayName("목록의 각 요청에 요청자와 처리자의 로그인 ID가 붙고, 없는 운영자는 null이다")
    void listAttachesLoginIds()
    {
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        saved(gemsAt(T0, 1));
        saved(gemsAt(T0.plusSeconds(1), 2).approve(4, T0.plusSeconds(5)));
        saved(gemsAt(T0.plusSeconds(2), 3).reject(99, null, T0.plusSeconds(6)));

        List<ApprovalView> views = approvalService.getApprovals(null, 0, 20).getContent();

        // 최근 순: 거절(처리자 99는 없음), 승인(처리자 supervisor01), 처리 전
        assertThat(views).extracting(ApprovalView::requestedByLoginId)
                .containsExactly("operator01", "operator01", "operator01");
        assertThat(views).extracting(ApprovalView::decidedByLoginId)
                .containsExactly(null, "supervisor01", null);
    }

    @Test
    @DisplayName("상세 조회는 요청 내용과 처리 결과, 로그인 ID를 돌려준다")
    void detail()
    {
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        ApprovalRequest rejected = saved(ApprovalRequest.statusChange(OPERATOR_ID, 7, PlayerStatus.LOCKED, T0)
                .reject(4, "재확인 필요", T0.plusSeconds(60)));

        ApprovalView view = approvalService.getApproval(rejected.id());

        assertThat(view.request()).isEqualTo(rejected);
        assertThat(view.request().status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(view.request().reason()).isEqualTo("재확인 필요");
        assertThat(view.requestedByLoginId()).isEqualTo("operator01");
        assertThat(view.decidedByLoginId()).isEqualTo("supervisor01");
    }

    @Test
    @DisplayName("없는 요청은 404이고, ID가 1보다 작으면 400이다")
    void detailErrors()
    {
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.getApproval(999));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.getApproval(0));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.getApproval(-1));
    }

    // ---- 승인과 적용 ----

    private static final long APPROVER_ID = 4;

    private void saveSupervisor()
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(APPROVER_ID, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
    }

    private List<AuditLogEntry> audits()
    {
        entityManager.flush();
        entityManager.clear();
        return auditLogRepository.findAll().stream().map(AuditLogEntity::toDomain).toList();
    }

    private ApprovalRequest storedRequest(long id)
    {
        entityManager.flush();
        entityManager.clear();
        return approvalRepository.findById(id).orElseThrow().toDomain();
    }

    private long pendingStatusChange(PlayerStatus newStatus)
    {
        return saved(ApprovalRequest.statusChange(OPERATOR_ID, 7, newStatus, T0)).id();
    }

    private long pendingGems(long delta)
    {
        return saved(ApprovalRequest.gemsAdjust(OPERATOR_ID, 7, delta, T0)).id();
    }

    @Test
    @DisplayName("상태 변경을 승인하면 플레이어가 바뀌고 요청은 APPROVED가 된다")
    void approvesStatusChange()
    {
        saveSupervisor();
        long id = pendingStatusChange(PlayerStatus.LOCKED);

        ApprovalView view = approvalService.approve(APPROVER_ID, id);

        Player player = storedPlayer();
        assertThat(player.status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(player.updatedAt()).isEqualTo(FixedClockConfig.NOW);
        // 닉네임과 재화는 그대로이다.
        assertThat(player.nickname()).isEqualTo("SilentFox");
        assertThat(player.gems()).isEqualTo(100);

        ApprovalRequest request = storedRequest(id);
        assertThat(request.status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(request.decidedBy()).isEqualTo(APPROVER_ID);
        assertThat(request.decidedAt()).isEqualTo(FixedClockConfig.NOW);
        assertThat(view.request()).isEqualTo(request);
        assertThat(view.requestedByLoginId()).isEqualTo("operator01");
        assertThat(view.decidedByLoginId()).isEqualTo("supervisor01");
    }

    @Test
    @DisplayName("재화 증감을 승인하면 잔액이 바뀐다")
    void approvesGemsAdjust()
    {
        long increase = pendingGems(50);
        long decrease = pendingGems(-120);

        approvalService.approve(APPROVER_ID, increase);
        assertThat(storedPlayer().gems()).isEqualTo(150);
        approvalService.approve(APPROVER_ID, decrease);
        assertThat(storedPlayer().gems()).isEqualTo(30);
        assertThat(storedPlayer().status()).isEqualTo(PlayerStatus.ACTIVE);
    }

    @Test
    @DisplayName("승인하면 요청자와 승인자를 함께 적은 변경 이력이 남는다")
    void writesAuditEntryWithRequesterAndApprover()
    {
        long statusId = pendingStatusChange(PlayerStatus.LOCKED);
        long gemsId = pendingGems(-40);

        approvalService.approve(APPROVER_ID, statusId);
        approvalService.approve(APPROVER_ID, gemsId);

        assertThat(audits()).containsExactlyInAnyOrder(
                new AuditLogEntry(OPERATOR_ID, 7, FixedClockConfig.NOW, "status", "ACTIVE", "LOCKED", APPROVER_ID),
                new AuditLogEntry(OPERATOR_ID, 7, FixedClockConfig.NOW, "gems", "100", "60", APPROVER_ID));
    }

    @Test
    @DisplayName("요청한 본인도 자기 요청을 승인할 수 있고 요청자와 승인자가 같게 기록된다(자기전결)")
    void requesterMayApproveOwnRequest()
    {
        long id = pendingGems(10);

        approvalService.approve(OPERATOR_ID, id);

        assertThat(storedPlayer().gems()).isEqualTo(110);
        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(audits()).containsExactly(
                new AuditLogEntry(OPERATOR_ID, 7, FixedClockConfig.NOW, "gems", "100", "110", OPERATOR_ID));
    }

    @Test
    @DisplayName("이미 처리된 요청은 다시 승인할 수 없고 변경이 두 번 적용되지 않는다")
    void cannotApproveTwice()
    {
        long id = pendingGems(10);
        approvalService.approve(APPROVER_ID, id);

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(5, id));

        assertThat(storedPlayer().gems()).isEqualTo(110);
        assertThat(audits()).hasSize(1);
    }

    @Test
    @DisplayName("거절되거나 취소된 요청은 승인할 수 없다")
    void cannotApproveRejectedOrCancelled()
    {
        long rejected = saved(ApprovalRequest.gemsAdjust(OPERATOR_ID, 7, 10, T0).reject(5, null, T0.plusSeconds(1))).id();
        long cancelled = saved(ApprovalRequest.gemsAdjust(OPERATOR_ID, 7, 10, T0).cancel(OPERATOR_ID, T0.plusSeconds(1))).id();

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, rejected));
        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, cancelled));

        assertThat(storedPlayer().gems()).isEqualTo(100);
        assertThat(storedRequest(rejected).status()).isEqualTo(ApprovalStatus.REJECTED);
    }

    @Test
    @DisplayName("요청한 뒤에 플레이어가 이미 그 상태가 되었으면 409이고 요청은 PENDING으로 남는다")
    void statusAlreadyChangedSinceRequest()
    {
        long id = pendingStatusChange(PlayerStatus.LOCKED);
        changeStoredPlayer(new Player(7, "SilentFox", PlayerStatus.LOCKED, 100, CREATED, CREATED));

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, id));

        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(audits()).isEmpty();
    }

    @Test
    @DisplayName("요청한 뒤에 잔액이 모자라게 되었으면 409이고 잔액과 요청은 그대로이다")
    void gemsNoLongerEnoughSinceRequest()
    {
        long id = pendingGems(-80);
        changeStoredPlayer(new Player(7, "SilentFox", PlayerStatus.ACTIVE, 50, CREATED, CREATED));

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, id));

        assertThat(storedPlayer().gems()).isEqualTo(50);
        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(audits()).isEmpty();
    }

    /** 이미 저장된 플레이어를 읽어서 값을 바꿔 저장한다. 같은 번호의 엔티티를 새로 만들어 저장하면 새 행으로 취급된다. */
    private void changeStoredPlayer(Player changed)
    {
        PlayerEntity stored = playerRepository.findById(changed.id()).orElseThrow();
        stored.updateFrom(changed);
        playerRepository.saveAndFlush(stored);
    }

    @Test
    @DisplayName("같은 플레이어의 요청 여러 건은 승인한 순서대로 누적해서 적용된다")
    void multipleRequestsAccumulate()
    {
        long first = pendingGems(-70);
        long second = pendingGems(-70);

        approvalService.approve(APPROVER_ID, first);
        // 두 번째는 잔액 30에서 70을 뺄 수 없다.
        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, second));

        assertThat(storedPlayer().gems()).isEqualTo(30);
        assertThat(storedRequest(second).status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("승인은 그 요청 하나만 처리하고 다른 요청은 그대로이다")
    void approvesOnlyThatRequest()
    {
        long target = pendingGems(10);
        long other = pendingGems(20);

        approvalService.approve(APPROVER_ID, target);

        assertThat(storedRequest(other).status()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(storedPlayer().gems()).isEqualTo(110);
    }

    @Test
    @DisplayName("없는 요청은 404, ID가 1보다 작으면 400, 대상 플레이어가 없으면 404이다")
    void approveErrors()
    {
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.approve(APPROVER_ID, 999));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.approve(APPROVER_ID, 0));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.approve(APPROVER_ID, -1));

        // 플레이어는 고객 데이터라서 요청이 가리키는 플레이어가 나중에 없어질 수 있다(외래 키 없이 번호로만 가리킨다).
        long orphan = saved(ApprovalRequest.gemsAdjust(OPERATOR_ID, 888, 10, T0)).id();
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.approve(APPROVER_ID, orphan));
        assertThat(storedRequest(orphan).status()).isEqualTo(ApprovalStatus.PENDING);
    }

    // ---- 거절과 취소 ----

    @Test
    @DisplayName("거절하면 REJECTED가 되고 사유와 처리 정보가 남으며 플레이어와 이력은 바뀌지 않는다")
    void rejects()
    {
        saveSupervisor();
        Player before = storedPlayer();
        long id = pendingGems(-50);

        ApprovalView view = approvalService.reject(APPROVER_ID, id, "  재확인 필요  ");

        ApprovalRequest request = storedRequest(id);
        assertThat(request.status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(request.decidedBy()).isEqualTo(APPROVER_ID);
        assertThat(request.decidedAt()).isEqualTo(FixedClockConfig.NOW);
        assertThat(request.reason()).isEqualTo("재확인 필요");
        assertThat(view.request()).isEqualTo(request);
        assertThat(view.decidedByLoginId()).isEqualTo("supervisor01");
        assertThat(storedPlayer()).isEqualTo(before);
        assertThat(audits()).isEmpty();
    }

    @Test
    @DisplayName("사유가 없거나 비어 있어도 거절할 수 있다")
    void rejectsWithoutReason()
    {
        long none = pendingGems(1);
        long blank = pendingGems(2);

        approvalService.reject(APPROVER_ID, none, null);
        approvalService.reject(APPROVER_ID, blank, "   ");

        assertThat(storedRequest(none).reason()).isNull();
        assertThat(storedRequest(blank).reason()).isNull();
        assertThat(storedRequest(none).status()).isEqualTo(ApprovalStatus.REJECTED);
    }

    @Test
    @DisplayName("사유가 200자를 넘으면 400이고 요청은 PENDING으로 남는다")
    void rejectReasonTooLong()
    {
        long id = pendingGems(1);

        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.reject(APPROVER_ID, id, "가".repeat(201)));

        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.PENDING);
        approvalService.reject(APPROVER_ID, id, "가".repeat(200));
        assertThat(storedRequest(id).reason()).hasSize(200);
    }

    @Test
    @DisplayName("이미 처리된 요청은 거절할 수 없고 처리 결과가 바뀌지 않는다")
    void cannotRejectFinishedRequest()
    {
        long approved = pendingGems(10);
        approvalService.approve(APPROVER_ID, approved);
        long cancelled = saved(ApprovalRequest.gemsAdjust(OPERATOR_ID, 7, 10, T0).cancel(OPERATOR_ID, T0.plusSeconds(1))).id();

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.reject(5, approved, "late"));
        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.reject(5, cancelled, "late"));

        assertThat(storedRequest(approved).status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(storedRequest(approved).reason()).isNull();
        assertThat(storedRequest(cancelled).status()).isEqualTo(ApprovalStatus.CANCELLED);
    }

    @Test
    @DisplayName("거절된 요청은 승인할 수 없다")
    void rejectedRequestCannotBeApproved()
    {
        long id = pendingGems(10);
        approvalService.reject(APPROVER_ID, id, null);

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(5, id));

        assertThat(storedPlayer().gems()).isEqualTo(100);
    }

    @Test
    @DisplayName("거절은 그 요청 하나만 처리한다")
    void rejectsOnlyThatRequest()
    {
        long target = pendingGems(10);
        long other = pendingGems(20);

        approvalService.reject(APPROVER_ID, target, null);

        assertThat(storedRequest(other).status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("요청한 본인은 취소할 수 있고 플레이어와 이력은 바뀌지 않는다")
    void cancels()
    {
        Player before = storedPlayer();
        long id = pendingStatusChange(PlayerStatus.LOCKED);

        ApprovalView view = approvalService.cancel(OPERATOR_ID, id);

        ApprovalRequest request = storedRequest(id);
        assertThat(request.status()).isEqualTo(ApprovalStatus.CANCELLED);
        assertThat(request.decidedBy()).isEqualTo(OPERATOR_ID);
        assertThat(request.decidedAt()).isEqualTo(FixedClockConfig.NOW);
        assertThat(request.reason()).isNull();
        assertThat(view.decidedByLoginId()).isEqualTo("operator01");
        assertThat(storedPlayer()).isEqualTo(before);
        assertThat(audits()).isEmpty();
    }

    @Test
    @DisplayName("다른 운영자는 취소할 수 없고(403) 요청은 PENDING으로 남는다")
    void othersCannotCancel()
    {
        long id = pendingGems(10);

        assertDomainError(ErrorCode.ACCESS_DENIED, () -> approvalService.cancel(APPROVER_ID, id));

        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.PENDING);
    }

    @Test
    @DisplayName("이미 처리된 요청은 본인도 취소할 수 없고, 다른 운영자에게는 처리 여부를 알려 주지 않는다")
    void cannotCancelFinishedRequest()
    {
        long id = pendingGems(10);
        approvalService.approve(APPROVER_ID, id);

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.cancel(OPERATOR_ID, id));
        assertDomainError(ErrorCode.ACCESS_DENIED, () -> approvalService.cancel(5, id));

        assertThat(storedRequest(id).status()).isEqualTo(ApprovalStatus.APPROVED);
    }

    @Test
    @DisplayName("취소된 요청은 승인할 수 없다")
    void cancelledRequestCannotBeApproved()
    {
        long id = pendingGems(10);
        approvalService.cancel(OPERATOR_ID, id);

        assertDomainError(ErrorCode.CONFLICT, () -> approvalService.approve(APPROVER_ID, id));

        assertThat(storedPlayer().gems()).isEqualTo(100);
    }

    @Test
    @DisplayName("거절과 취소에서도 없는 요청은 404, ID가 1보다 작으면 400이다")
    void rejectAndCancelErrors()
    {
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.reject(APPROVER_ID, 999, null));
        assertDomainError(ErrorCode.NOT_FOUND, () -> approvalService.cancel(OPERATOR_ID, 999));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.reject(APPROVER_ID, 0, null));
        assertDomainError(ErrorCode.INVALID_INPUT, () -> approvalService.cancel(OPERATOR_ID, -1));
    }
}
