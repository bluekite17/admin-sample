package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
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
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 같은 플레이어를 다른 요청이 먼저 바꾼 경우(낙관적 잠금)를 확인한다. 실제로 스레드를 동시에 돌리면 결과가
 * 타이밍에 따라 달라져서, 서비스가 읽은 플레이어를 "읽은 뒤에 다른 요청이 바꾼 낡은 상태"로 바꿔치기해 같은 상황을
 * 항상 똑같이 만든다. 서비스의 롤백을 보려고 테스트 메서드를 트랜잭션으로 감싸지 않는다
 * (PlayerUpdateRollbackTest와 같은 이유).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/player-concurrent-update-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
class PlayerConcurrentUpdateTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant REQUESTED = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant OTHER_CHANGE = Instant.parse("2026-11-15T00:00:00Z");

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private PlayerService playerService;

    @Autowired
    private ApprovalRequestRepository approvalRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @MockitoSpyBean
    private PlayerRepository playerRepository;

    private long requestId;

    @BeforeEach
    void setUp()
    {
        reset(playerRepository);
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

    /** 서비스가 읽은 뒤에 다른 요청이 먼저 재화를 +50 바꾼 상황을 만든다. 서비스는 바꾸기 전의 낡은 플레이어를 받는다. */
    private void anotherRequestChangesGemsAfterServiceReads()
    {
        PlayerEntity stale = playerRepository.findById(7L).orElseThrow();

        PlayerEntity fresh = playerRepository.findById(7L).orElseThrow();
        fresh.updateFrom(fresh.toDomain().withGemsAdjusted(50, OTHER_CHANGE));
        playerRepository.saveAndFlush(fresh);

        doReturn(Optional.of(stale)).when(playerRepository).findById(7L);
    }

    private Player storedPlayer()
    {
        // 낡은 값을 돌려주도록 바꿔치기한 것을 걷어내고 실제 저장된 값을 읽는다.
        reset(playerRepository);
        return playerRepository.findById(7L).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("기준: 다른 요청이 끼어들지 않으면 승인으로 재화가 바뀐다")
    void approvalAppliesWhenNothingInterferes()
    {
        approvalService.approve(4, requestId);

        assertThat(storedPlayer().gems()).isEqualTo(60);
    }

    @Test
    @DisplayName("승인하는 사이에 다른 요청이 플레이어를 바꿨으면 승인은 실패하고 그 변경이 지켜진다")
    void approvalFailsWhenPlayerWasChangedByAnotherRequest()
    {
        anotherRequestChangesGemsAfterServiceReads();

        assertThatThrownBy(() -> approvalService.approve(4, requestId))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // 먼저 끝난 변경(+50)이 그대로 남고, 이 승인이 덮어쓰지 않았다.
        assertThat(storedPlayer().gems()).isEqualTo(150);
        // 승인 요청도 되돌려져 PENDING으로 남고, 이력도 남지 않는다.
        assertThat(approvalRepository.findById(requestId).orElseThrow().toDomain().status())
                .isEqualTo(ApprovalStatus.PENDING);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("실패한 승인은 최신 상태를 기준으로 다시 승인하면 정상적으로 처리된다")
    void canApproveAgainAfterConflict()
    {
        anotherRequestChangesGemsAfterServiceReads();
        assertThatThrownBy(() -> approvalService.approve(4, requestId))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        reset(playerRepository);
        approvalService.approve(4, requestId);

        assertThat(storedPlayer().gems()).isEqualTo(110);
        assertThat(approvalRepository.findById(requestId).orElseThrow().toDomain().status())
                .isEqualTo(ApprovalStatus.APPROVED);
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("닉네임을 수정하는 사이에 다른 요청이 플레이어를 바꿨으면 수정은 실패하고 그 변경이 지켜진다")
    void nicknameUpdateFailsWhenPlayerWasChangedByAnotherRequest()
    {
        anotherRequestChangesGemsAfterServiceReads();

        assertThatThrownBy(() -> playerService.updateNickname(3, 7, "SilentWolf"))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Player stored = storedPlayer();
        assertThat(stored.nickname()).isEqualTo("SilentFox");
        assertThat(stored.gems()).isEqualTo(150);
        assertThat(auditLogRepository.count()).isZero();
    }
}
