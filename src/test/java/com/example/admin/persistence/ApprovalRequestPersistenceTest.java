package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.model.ApprovalRequest;
import com.example.admin.domain.model.ApprovalStatus;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.PlayerStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

/**
 * 승인 요청을 저장했다가 다시 읽었을 때 같은 값이 되는지 실제 SQLite 파일로 확인한다.
 * 테스트마다 트랜잭션이 롤백되므로 서로 영향을 주지 않는다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/approval-persistence-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ApprovalRequestPersistenceTest
{
    // SQLite가 밀리초까지만 저장하므로 밀리초 단위 값을 쓴다.
    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00.123Z");
    private static final Instant T1 = Instant.parse("2026-12-01T09:05:30.456Z");

    @Autowired
    private ApprovalRequestRepository repository;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private EntityManager entityManager;

    // 요청에 쓰는 운영자(요청자 3, 처리자 4와 5)가 있어야 서비스 조회에서 로그인 ID가 붙는다. 플레이어는
    // 번호로만 가리키므로 저장해 둘 필요가 없다.
    @BeforeEach
    void saveReferences()
    {
        operatorRepository.save(OperatorEntity.from(new Operator(3, "operator01", "hash", OperatorLevel.OPERATOR)));
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        operatorRepository.save(OperatorEntity.from(new Operator(5, "supervisor02", "hash", OperatorLevel.SUPERVISOR)));
        flushAndClear();
    }

    /** 변경 내용을 DB에 내보내고 1차 캐시를 비워, 다음 조회가 실제로 DB에서 읽게 한다. */
    private void flushAndClear()
    {
        entityManager.flush();
        entityManager.clear();
    }

    private ApprovalRequest saveAndReload(ApprovalRequest request)
    {
        Long id = repository.save(ApprovalRequestEntity.from(request)).getId();
        flushAndClear();
        return repository.findById(id).orElseThrow().toDomain();
    }

    @Test
    @DisplayName("새 요청을 저장하면 번호가 붙고, 다시 읽으면 번호를 뺀 나머지가 같다")
    void statusChangeRoundTrip()
    {
        ApprovalRequest request = ApprovalRequest.statusChange(3, 7, PlayerStatus.LOCKED, T0);

        ApprovalRequest loaded = saveAndReload(request);

        assertThat(loaded.id()).isNotNull().isPositive();
        assertThat(loaded).isEqualTo(new ApprovalRequest(loaded.id(), request.type(), 7, 3,
                PlayerStatus.LOCKED, null, ApprovalStatus.PENDING, T0, null, null, null));
    }

    @Test
    @DisplayName("재화 증감 요청은 음수 증감량과 비어 있는 상태 값을 그대로 저장한다")
    void gemsAdjustRoundTrip()
    {
        ApprovalRequest loaded = saveAndReload(ApprovalRequest.gemsAdjust(3, 7, -500, T0));

        assertThat(loaded.gemsDelta()).isEqualTo(-500L);
        assertThat(loaded.newStatus()).isNull();
        assertThat(loaded.decidedBy()).isNull();
        assertThat(loaded.decidedAt()).isNull();
        assertThat(loaded.reason()).isNull();
    }

    @Test
    @DisplayName("거절한 요청은 처리한 운영자, 시각, 사유를 저장한다")
    void rejectedRoundTrip()
    {
        ApprovalRequest rejected = ApprovalRequest.statusChange(3, 7, PlayerStatus.LOCKED, T0)
                .reject(4, "재확인이 필요함", T1);

        ApprovalRequest loaded = saveAndReload(rejected);

        assertThat(loaded.status()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(loaded.decidedBy()).isEqualTo(4L);
        assertThat(loaded.decidedAt()).isEqualTo(T1);
        assertThat(loaded.reason()).isEqualTo("재확인이 필요함");
    }

    @Test
    @DisplayName("읽어 온 행에 처리 결과를 반영하면 새 행이 아니라 같은 행이 갱신된다")
    void savingAgainUpdatesTheSameRow()
    {
        Long id = repository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, 100, T0))).getId();
        flushAndClear();

        ApprovalRequestEntity entity = repository.findById(id).orElseThrow();
        entity.updateFrom(entity.toDomain().approve(4, T1));
        flushAndClear();

        assertThat(repository.count()).isEqualTo(1);
        ApprovalRequest loaded = repository.findById(id).orElseThrow().toDomain();
        assertThat(loaded.id()).isEqualTo(id);
        assertThat(loaded.status()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(loaded.decidedBy()).isEqualTo(4L);
        assertThat(loaded.decidedAt()).isEqualTo(T1);
        // 요청 내용은 바뀌지 않는다.
        assertThat(loaded.gemsDelta()).isEqualTo(100L);
        assertThat(loaded.requestedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("읽어 온 뒤에 다른 곳에서 먼저 바꾼 요청을 저장하면 낙관적 잠금으로 실패한다")
    void staleCopyCannotOverwrite()
    {
        Long id = repository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, 100, T0))).getId();
        flushAndClear();

        // 두 운영자가 같은 요청을 읽어 갔다고 본다. 둘째 복사본은 영속성 컨텍스트에서 떼어 낸다.
        ApprovalRequestEntity staleCopy = repository.findById(id).orElseThrow();
        entityManager.detach(staleCopy);
        ApprovalRequestEntity first = repository.findById(id).orElseThrow();
        first.updateFrom(first.toDomain().approve(4, T1));
        repository.saveAndFlush(first);

        staleCopy.updateFrom(staleCopy.toDomain().reject(5, "late", T1));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> repository.saveAndFlush(staleCopy))
                .isInstanceOf(org.springframework.orm.ObjectOptimisticLockingFailureException.class);
        // 먼저 처리한 결과만 남는다.
        flushAndClear();
        assertThat(repository.findById(id).orElseThrow().toDomain().status()).isEqualTo(ApprovalStatus.APPROVED);
    }

    @Test
    @DisplayName("요청마다 다른 번호가 붙는다")
    void idsAreDistinct()
    {
        Long first = repository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, 1, T0))).getId();
        Long second = repository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, 1, T0))).getId();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("요청 상태와 새 플레이어 상태는 선언 순서의 숫자로, 종류는 컨텐츠별 구간의 코드로 저장된다")
    void enumsAreStoredAsExpected()
    {
        repository.save(ApprovalRequestEntity.from(ApprovalRequest.statusChange(3, 7, PlayerStatus.LOCKED, T0)));
        flushAndClear();

        Object[] row = (Object[]) entityManager
                .createNativeQuery("select type, status, new_status from approval_requests").getSingleResult();

        // PENDING은 ApprovalStatus의 0번째, LOCKED는 PlayerStatus의 1번째이다.
        assertThat(((Number) row[0]).intValue()).isEqualTo(100);
        assertThat(((Number) row[1]).intValue()).isZero();
        assertThat(((Number) row[2]).intValue()).isEqualTo(1);

        repository.deleteAll();
        repository.save(ApprovalRequestEntity.from(
                ApprovalRequest.gemsAdjust(3, 7, 5, T0).cancel(3, T1)));
        flushAndClear();
        Object[] second = (Object[]) entityManager
                .createNativeQuery("select type, status from approval_requests").getSingleResult();
        // GEMS_ADJUST는 200번대이고, CANCELLED는 ApprovalStatus의 3번째이다.
        assertThat(((Number) second[0]).intValue()).isEqualTo(200);
        assertThat(((Number) second[1]).intValue()).isEqualTo(3);
    }
}
