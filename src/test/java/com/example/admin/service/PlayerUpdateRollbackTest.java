package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.domain.model.PlayerStatus;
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
 * 닉네임 수정과 변경 이력 저장이 한 트랜잭션으로 묶여 있는지 확인한다.
 *
 * <p>이 테스트는 테스트 메서드를 트랜잭션으로 감싸지 않는다. 감싸면 서비스의 트랜잭션이 테스트의 트랜잭션에
 * 합류해서, 서비스가 롤백을 하는지가 아니라 테스트가 롤백을 하는지를 보게 된다.
 * 그래서 실제 커밋과 롤백이 일어나는 {@code @SpringBootTest}를 쓰고, 결과는 저장소에서 다시 읽어 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/update-rollback-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
class PlayerUpdateRollbackTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    private static final long OPERATOR_ID = 3;

    @Autowired
    private PlayerService playerService;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    // 실제 저장소를 감싼 스파이. 평소에는 진짜로 저장하고, 테스트가 정할 때만 실패시킨다.
    @MockitoSpyBean
    private AuditLogRepository auditLogRepository;

    @BeforeEach
    void setUp()
    {
        reset(auditLogRepository);
        // 이력과 요청을 먼저 지우고, 운영자와 플레이어를 나중에 지운다.
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(new Operator(OPERATOR_ID, "operator01", "hash", OperatorLevel.OPERATOR)));
        playerRepository.save(PlayerEntity.from(
                new Player(7, "SilentFox", PlayerStatus.ACTIVE, 1200, CREATED, CREATED)));
    }

    private Player stored()
    {
        return playerRepository.findById(7L).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("기준: 이력 저장이 실패하지 않으면 닉네임과 이력이 함께 저장된다")
    void bothAreSavedWhenNothingFails()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        assertThat(stored().nickname()).isEqualTo("NightOwl");
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("이력 저장이 실패하면 닉네임 수정도 함께 취소된다")
    void playerChangeIsRolledBackWhenAuditSaveFails()
    {
        Player before = stored();
        doThrow(new DataIntegrityViolationException("simulated audit failure"))
                .when(auditLogRepository).save(any(AuditLogEntity.class));

        assertThatThrownBy(() -> playerService.updateNickname(OPERATOR_ID, 7, "NightOwl"))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 닉네임도 수정 시각도 그대로이고, 이력도 남지 않는다.
        assertThat(stored()).isEqualTo(before);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("실패한 뒤에도 같은 수정을 다시 시도하면 정상적으로 저장된다")
    void canRetryAfterFailure()
    {
        doThrow(new DataIntegrityViolationException("simulated audit failure"))
                .when(auditLogRepository).save(any(AuditLogEntity.class));
        assertThatThrownBy(() -> playerService.updateNickname(OPERATOR_ID, 7, "NightOwl"))
                .isInstanceOf(DataIntegrityViolationException.class);

        reset(auditLogRepository);
        playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        assertThat(stored().nickname()).isEqualTo("NightOwl");
        assertThat(auditLogRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("닉네임이 같아 바뀐 것이 없으면 이력 저장을 시도하지 않는다")
    void noAuditAttemptWhenNothingChanged()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "SilentFox");

        org.mockito.Mockito.verify(auditLogRepository, org.mockito.Mockito.never()).save(any());
        assertThat(auditLogRepository.count()).isZero();
    }
}
