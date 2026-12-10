package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

/**
 * 도메인 모델을 저장했다가 다시 읽었을 때 같은 값이 되는지 실제 SQLite 파일로 확인한다.
 * 테스트마다 트랜잭션이 롤백되므로 서로 영향을 주지 않는다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/persistence-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
// 기본 설정은 내장 DB로 바꿔 끼우려 하는데, 이 프로젝트에는 내장 DB가 없으므로 실제 SQLite를 그대로 쓴다.
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PersistenceMappingTest
{
    private static final Instant CREATED = Instant.parse("2026-11-01T00:00:00.123Z");
    private static final Instant LATER = Instant.parse("2026-11-02T09:30:15.456Z");

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private EntityManager entityManager;

    /** 변경 내용을 DB에 내보내고 1차 캐시를 비워, 다음 조회가 실제로 DB에서 읽게 한다. */
    private void flushAndClear()
    {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("플레이어를 저장하고 다시 읽으면 도메인 모델이 같다")
    void playerRoundTrip()
    {
        Player player = new Player(1, "hero", PlayerStatus.LOCKED, 1500, CREATED, LATER);

        playerRepository.save(PlayerEntity.from(player));
        flushAndClear();

        Player loaded = playerRepository.findById(1L).orElseThrow().toDomain();
        assertThat(loaded).isEqualTo(player);
    }

    @Test
    @DisplayName("플레이어 상태는 선언 순서의 숫자로, 운영자 레벨은 10단위 코드로 저장된다")
    void enumsAreStoredAsNumbers()
    {
        playerRepository.save(PlayerEntity.from(new Player(1, "hero", PlayerStatus.LOCKED, 0, CREATED, CREATED)));
        operatorRepository.save(OperatorEntity.from(new Operator(1, "admin01", "hash", OperatorLevel.SUPERVISOR)));
        flushAndClear();

        Number status = (Number) entityManager.createNativeQuery("select status from players where id = 1")
                .getSingleResult();
        Number level = (Number) entityManager.createNativeQuery("select level from operators where id = 1")
                .getSingleResult();
        assertThat(status.intValue()).isEqualTo(PlayerStatus.LOCKED.ordinal());
        assertThat(level.intValue()).isEqualTo(30);
    }

    @Test
    @DisplayName("플레이어를 수정해 저장하면 바뀐 값이 반영된다")
    void playerUpdate()
    {
        Player original = new Player(1, "hero", PlayerStatus.ACTIVE, 100, CREATED, CREATED);
        playerRepository.save(PlayerEntity.from(original));
        flushAndClear();

        PlayerEntity stored = playerRepository.findById(1L).orElseThrow();
        stored.updateFrom(original.withNickname("legend", LATER));
        playerRepository.save(stored);
        flushAndClear();

        Player loaded = playerRepository.findById(1L).orElseThrow().toDomain();
        assertThat(loaded.nickname()).isEqualTo("legend");
        assertThat(loaded.updatedAt()).isEqualTo(LATER);
        assertThat(loaded.createdAt()).isEqualTo(CREATED);
        assertThat(playerRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("운영자를 저장하고 다시 읽으면 도메인 모델이 같다")
    void operatorRoundTrip()
    {
        Operator operator = new Operator(1, "supervisor01", "hash-value", OperatorLevel.SUPERVISOR);

        operatorRepository.save(OperatorEntity.from(operator));
        flushAndClear();

        Operator loaded = operatorRepository.findById(1L).orElseThrow().toDomain();
        assertThat(loaded).isEqualTo(operator);
    }

    @Test
    @DisplayName("같은 로그인 ID의 운영자는 저장할 수 없다")
    void loginIdMustBeUnique()
    {
        operatorRepository.saveAndFlush(
                OperatorEntity.from(new Operator(1, "admin01", "hash", OperatorLevel.VIEWER)));

        OperatorEntity duplicate = OperatorEntity.from(new Operator(2, "admin01", "hash", OperatorLevel.OPERATOR));

        // SQLite의 오류 코드는 Spring이 DataIntegrityViolationException으로 바꿔 주지 않고 JpaSystemException으로 올라온다.
        // 그래서 예외 종류 대신 DB가 낸 제약 위반 메시지로 확인한다.
        assertThatThrownBy(() -> operatorRepository.saveAndFlush(duplicate))
                .hasMessageContaining("UNIQUE constraint failed");
    }

    /**
     * 이력이 가리키는 운영자(1, 승인자 4)를 저장한다.
     * 플레이어는 번호로만 가리키므로 저장해 둘 필요가 없다.
     */
    private void saveAuditReferences()
    {
        operatorRepository.save(OperatorEntity.from(new Operator(1, "operator01", "hash", OperatorLevel.OPERATOR)));
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        flushAndClear();
    }

    @Test
    @DisplayName("변경 이력은 저장할 때 번호가 붙고, 다시 읽으면 도메인 모델이 같다")
    void auditLogRoundTrip()
    {
        saveAuditReferences();
        AuditLogEntry entry = new AuditLogEntry(1, 2, CREATED, "nickname", "hero", "legend");

        AuditLogEntity saved = auditLogRepository.save(AuditLogEntity.from(entry));
        flushAndClear();

        assertThat(saved.getId()).isNotNull();
        AuditLogEntry loaded = auditLogRepository.findById(saved.getId()).orElseThrow().toDomain();
        assertThat(loaded).isEqualTo(entry);
    }

    @Test
    @DisplayName("승인을 거친 변경 이력은 승인한 운영자도 저장했다가 다시 읽는다")
    void auditLogWithApproverRoundTrip()
    {
        saveAuditReferences();
        AuditLogEntry entry = new AuditLogEntry(1, 2, CREATED, "gems", "100", "200", 4L);

        Long id = auditLogRepository.save(AuditLogEntity.from(entry)).getId();
        flushAndClear();

        assertThat(auditLogRepository.findById(id).orElseThrow().toDomain()).isEqualTo(entry);
        assertThat(auditLogRepository.findById(id).orElseThrow().toDomain().approvedBy()).isEqualTo(4L);
    }

    @Test
    @DisplayName("변경 이력의 번호는 저장할 때마다 새로 붙는다")
    void auditLogIdsAreGenerated()
    {
        saveAuditReferences();
        AuditLogEntry entry = new AuditLogEntry(1, 2, CREATED, "nickname", "a", "b");

        AuditLogEntity first = auditLogRepository.save(AuditLogEntity.from(entry));
        AuditLogEntity second = auditLogRepository.save(AuditLogEntity.from(entry));

        assertThat(second.getId()).isGreaterThan(first.getId());
    }
}
