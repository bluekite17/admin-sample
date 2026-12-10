package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/service-update-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlayerService.class, FixedClockConfig.class})
class PlayerUpdateServiceTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant UPDATED = Instant.parse("2026-10-05T12:30:00Z");
    // 플레이어 ID(7)와 구별되는 값으로 둔다.
    private static final long OPERATOR_ID = 3;

    @Autowired
    private PlayerService playerService;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void savePlayer()
    {
        // 이력과 요청을 먼저 지우고, 운영자와 플레이어를 나중에 지운다.
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(new Operator(OPERATOR_ID, "operator01", "hash", OperatorLevel.OPERATOR)));
        // 다른 운영자가 수정하는 테스트용
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        playerRepository.saveAndFlush(PlayerEntity.from(
                new Player(7, "SilentFox", PlayerStatus.LOCKED, 1200, CREATED, UPDATED)));
    }

    /** 영속성 컨텍스트의 캐시가 아니라 DB에 실제로 저장된 값을 읽는다. */
    private Player stored(long id)
    {
        entityManager.flush();
        entityManager.clear();
        return playerRepository.findById(id).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("닉네임을 바꾸면 수정 시각이 갱신되고 DB에 저장된다")
    void updatesNickname()
    {
        Player result = playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        assertThat(result.nickname()).isEqualTo("NightOwl");
        assertThat(result.updatedAt()).isEqualTo(FixedClockConfig.NOW);
        assertThat(stored(7)).isEqualTo(result);
    }

    @Test
    @DisplayName("잠금 상태, 재화, 생성 시각은 그대로 둔다")
    void keepsOtherFields()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        Player stored = stored(7);
        assertThat(stored.status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(stored.gems()).isEqualTo(1200);
        assertThat(stored.createdAt()).isEqualTo(CREATED);
        assertThat(stored.id()).isEqualTo(7);
    }

    @Test
    @DisplayName("앞뒤 공백은 떼어 저장한다")
    void stripsWhitespace()
    {
        assertThat(playerService.updateNickname(OPERATOR_ID, 7, "  NightOwl  ").nickname()).isEqualTo("NightOwl");
        assertThat(stored(7).nickname()).isEqualTo("NightOwl");
    }

    @Test
    @DisplayName("한글과 밑줄, 숫자가 든 닉네임으로 바꿀 수 있다")
    void acceptsAllowedCharacters()
    {
        assertThat(playerService.updateNickname(OPERATOR_ID, 7, "별빛_사냥꾼9").nickname()).isEqualTo("별빛_사냥꾼9");
    }

    @Test
    @DisplayName("대소문자만 바꾸는 것도 변경이다")
    void caseChangeIsAChange()
    {
        Player result = playerService.updateNickname(OPERATOR_ID, 7, "silentfox");

        assertThat(result.nickname()).isEqualTo("silentfox");
        assertThat(result.updatedAt()).isEqualTo(FixedClockConfig.NOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SilentFox", "  SilentFox  "})
    @DisplayName("지금과 같은 닉네임이면 아무것도 쓰지 않고 수정 시각도 바뀌지 않는다")
    void sameNicknameIsNoOp(String same)
    {
        Player result = playerService.updateNickname(OPERATOR_ID, 7, same);

        assertThat(result.nickname()).isEqualTo("SilentFox");
        assertThat(result.updatedAt()).isEqualTo(UPDATED);
        assertThat(stored(7).updatedAt()).isEqualTo(UPDATED);
        assertThat(auditLogRepository.count()).isZero();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "has space", "bad<name>", "100%", "emoji😀", "a-b", "a.b", "abcdefghijklmnopqrstu"})
    @DisplayName("닉네임 규칙을 어기면 INVALID_INPUT이고 저장된 값은 그대로다")
    void invalidNicknameIsRejected(String nickname)
    {
        assertThatThrownBy(() -> playerService.updateNickname(OPERATOR_ID, 7, nickname))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));

        Player stored = stored(7);
        assertThat(stored.nickname()).isEqualTo("SilentFox");
        assertThat(stored.updatedAt()).isEqualTo(UPDATED);
        assertThat(auditLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("닉네임 길이는 20자까지 받는다")
    void maxLengthIsAccepted()
    {
        String twenty = "a".repeat(20);

        assertThat(playerService.updateNickname(OPERATOR_ID, 7, twenty).nickname()).isEqualTo(twenty);
    }

    @Test
    @DisplayName("없는 플레이어는 NOT_FOUND다")
    void missingPlayer()
    {
        assertThatThrownBy(() -> playerService.updateNickname(OPERATOR_ID, 999, "NightOwl"))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND))
                .hasMessageContaining("999");
        assertThat(playerRepository.count()).isEqualTo(1);
        assertThat(auditLogRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("1보다 작은 ID는 INVALID_INPUT이다")
    void nonPositiveId(long playerId)
    {
        assertThatThrownBy(() -> playerService.updateNickname(OPERATOR_ID, playerId, "NightOwl"))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    private java.util.List<AuditLogEntry> history()
    {
        entityManager.flush();
        entityManager.clear();
        return auditLogRepository.findAll().stream().map(AuditLogEntity::toDomain).toList();
    }

    @Test
    @DisplayName("닉네임을 바꾸면 수정한 운영자, 대상, 시각, 이전 값과 새 값이 이력으로 한 건 남는다")
    void recordsHistory()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        assertThat(history()).containsExactly(new AuditLogEntry(
                OPERATOR_ID, 7, FixedClockConfig.NOW, PlayerService.FIELD_NICKNAME, "SilentFox", "NightOwl"));
    }

    @Test
    @DisplayName("이력의 시각은 플레이어의 수정 시각과 같다")
    void historyTimeMatchesUpdatedAt()
    {
        Player result = playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");

        assertThat(history()).singleElement().extracting(AuditLogEntry::changedAt).isEqualTo(result.updatedAt());
    }

    @Test
    @DisplayName("이력에는 공백을 뗀 닉네임이 기록된다")
    void historyHasNormalizedValues()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "  NightOwl  ");

        assertThat(history()).singleElement().extracting(AuditLogEntry::afterValue).isEqualTo("NightOwl");
    }

    @Test
    @DisplayName("대소문자만 바꿔도 이력이 남는다")
    void caseChangeIsRecorded()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "silentfox");

        assertThat(history()).singleElement().satisfies(entry ->
        {
            assertThat(entry.beforeValue()).isEqualTo("SilentFox");
            assertThat(entry.afterValue()).isEqualTo("silentfox");
        });
    }

    @Test
    @DisplayName("여러 번 바꾸면 바꾼 횟수만큼 이력이 쌓이고 이전 값이 이어진다")
    void historyAccumulates()
    {
        playerService.updateNickname(OPERATOR_ID, 7, "NightOwl");
        playerService.updateNickname(4, 7, "DayOwl");

        assertThat(history()).extracting(AuditLogEntry::operatorId, AuditLogEntry::beforeValue, AuditLogEntry::afterValue)
                .containsExactlyInAnyOrder(
                        org.assertj.core.api.Assertions.tuple(OPERATOR_ID, "SilentFox", "NightOwl"),
                        org.assertj.core.api.Assertions.tuple(4L, "NightOwl", "DayOwl"));
    }

    @Test
    @DisplayName("운영자 ID가 잘못되면 플레이어도 바꾸지 않고 이력도 남기지 않는다")
    void invalidOperatorChangesNothing()
    {
        assertThatThrownBy(() -> playerService.updateNickname(0, 7, "NightOwl"))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));

        assertThat(auditLogRepository.count()).isZero();
        assertThat(stored(7).nickname()).isEqualTo("SilentFox");
    }
}
