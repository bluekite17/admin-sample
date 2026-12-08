package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.AuditLogEntry;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.AuditLogEntity;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/audit-service-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AuditLogService.class)
class AuditLogServiceTest
{
    private static final Instant T0 = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private OperatorRepository operatorRepository;

    @BeforeEach
    void setUp()
    {
        auditLogRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(new Operator(3, "operator01", "hash", OperatorLevel.OPERATOR)));
        operatorRepository.save(OperatorEntity.from(new Operator(4, "supervisor01", "hash", OperatorLevel.SUPERVISOR)));
        savePlayer(7);
        savePlayer(8);
        savePlayer(9); // 이력이 없는 플레이어
    }

    private void savePlayer(long id)
    {
        playerRepository.save(PlayerEntity.from(
                new Player(id, "player" + id, PlayerStatus.ACTIVE, 0, T0, T0)));
    }

    private void saveLog(long operatorId, long playerId, Instant at, String before, String after)
    {
        auditLogRepository.saveAndFlush(AuditLogEntity.from(
                new AuditLogEntry(operatorId, playerId, at, "nickname", before, after)));
    }

    @Test
    @DisplayName("최근 변경이 먼저 나온다")
    void newestFirst()
    {
        saveLog(3, 7, T0.plusSeconds(10), "a", "b");
        saveLog(3, 7, T0.plusSeconds(30), "c", "d");
        saveLog(3, 7, T0.plusSeconds(20), "b", "c");

        Page<AuditLogView> result = auditLogService.getAuditLogs(7, 0, 20);

        assertThat(result.getContent()).extracting(view -> view.entry().afterValue()).containsExactly("d", "c", "b");
    }

    @Test
    @DisplayName("같은 시각의 이력은 나중에 저장된 것이 먼저 나온다")
    void sameTimeKeepsInsertionOrderReversed()
    {
        saveLog(3, 7, T0, "a", "b");
        saveLog(3, 7, T0, "b", "c");
        saveLog(3, 7, T0, "c", "d");

        assertThat(auditLogService.getAuditLogs(7, 0, 20).getContent())
                .extracting(view -> view.entry().afterValue()).containsExactly("d", "c", "b");
    }

    @Test
    @DisplayName("다른 플레이어의 이력은 섞이지 않는다")
    void onlyThatPlayer()
    {
        saveLog(3, 7, T0, "a", "b");
        saveLog(3, 8, T0.plusSeconds(1), "x", "y");

        assertThat(auditLogService.getAuditLogs(7, 0, 20).getContent())
                .extracting(view -> view.entry().targetPlayerId()).containsOnly(7L);
        assertThat(auditLogService.getAuditLogs(8, 0, 20).getContent())
                .extracting(view -> view.entry().afterValue()).containsExactly("y");
    }

    @Test
    @DisplayName("페이지로 나누면 순서가 이어지고 겹치거나 빠지는 것이 없다")
    void paging()
    {
        for (int i = 1; i <= 5; i++)
        {
            saveLog(3, 7, T0.plusSeconds(i), "v" + (i - 1), "v" + i);
        }

        Page<AuditLogView> first = auditLogService.getAuditLogs(7, 0, 2);
        Page<AuditLogView> second = auditLogService.getAuditLogs(7, 1, 2);
        Page<AuditLogView> third = auditLogService.getAuditLogs(7, 2, 2);

        assertThat(first.getTotalElements()).isEqualTo(5);
        assertThat(first.getTotalPages()).isEqualTo(3);
        List<String> all = List.of(first, second, third).stream()
                .flatMap(page -> page.getContent().stream()).map(view -> view.entry().afterValue()).toList();
        assertThat(all).containsExactly("v5", "v4", "v3", "v2", "v1");
    }

    @Test
    @DisplayName("이력마다 수정한 운영자의 로그인 ID가 붙는다")
    void operatorLoginIdIsAttached()
    {
        saveLog(3, 7, T0.plusSeconds(1), "a", "b");
        saveLog(4, 7, T0.plusSeconds(2), "b", "c");
        saveLog(3, 7, T0.plusSeconds(3), "c", "d");

        assertThat(auditLogService.getAuditLogs(7, 0, 20).getContent())
                .extracting(AuditLogView::operatorLoginId)
                .containsExactly("operator01", "supervisor01", "operator01");
    }

    @Test
    @DisplayName("승인을 거친 이력에는 승인한 운영자의 로그인 ID도 붙고, 바로 수정한 이력은 null이다")
    void approverLoginIdIsAttached()
    {
        auditLogRepository.saveAndFlush(AuditLogEntity.from(
                new AuditLogEntry(3, 7, T0.plusSeconds(1), "nickname", "a", "b")));
        auditLogRepository.saveAndFlush(AuditLogEntity.from(
                new AuditLogEntry(3, 7, T0.plusSeconds(2), "gems", "100", "200", 4L)));
        auditLogRepository.saveAndFlush(AuditLogEntity.from(
                new AuditLogEntry(3, 7, T0.plusSeconds(3), "status", "ACTIVE", "LOCKED", 99L)));

        List<AuditLogView> views = auditLogService.getAuditLogs(7, 0, 20).getContent();

        // 최근 순: 승인자 99는 지금은 없음, 승인자 supervisor01, 바로 수정
        assertThat(views).extracting(view -> view.entry().approvedBy()).containsExactly(99L, 4L, null);
        assertThat(views).extracting(AuditLogView::approvedByLoginId).containsExactly(null, "supervisor01", null);
        assertThat(views).extracting(AuditLogView::operatorLoginId)
                .containsExactly("operator01", "operator01", "operator01");
    }

    @Test
    @DisplayName("수정한 운영자가 지금은 없으면 로그인 ID는 null이고 이력은 그대로 나온다")
    void missingOperatorHasNullLoginId()
    {
        saveLog(99, 7, T0, "a", "b");

        List<AuditLogView> content = auditLogService.getAuditLogs(7, 0, 20).getContent();

        assertThat(content).hasSize(1);
        assertThat(content.get(0).entry().operatorId()).isEqualTo(99);
        assertThat(content.get(0).operatorLoginId()).isNull();
    }

    @Test
    @DisplayName("범위를 넘는 페이지는 빈 목록이다")
    void pageBeyondEnd()
    {
        saveLog(3, 7, T0, "a", "b");

        Page<AuditLogView> result = auditLogService.getAuditLogs(7, 5, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("이력이 없는 플레이어는 오류가 아니라 빈 목록이다")
    void noHistoryIsEmptyPage()
    {
        Page<AuditLogView> result = auditLogService.getAuditLogs(9, 0, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
    }

    @Test
    @DisplayName("없는 플레이어는 NOT_FOUND다")
    void missingPlayer()
    {
        assertThatThrownBy(() -> auditLogService.getAuditLogs(999, 0, 20))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND))
                .hasMessageContaining("999");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("1보다 작은 플레이어 ID는 INVALID_INPUT이다")
    void nonPositiveId(long playerId)
    {
        assertThatThrownBy(() -> auditLogService.getAuditLogs(playerId, 0, 20))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("페이지 번호와 크기가 범위를 벗어나면 INVALID_INPUT이다")
    void invalidPaging()
    {
        for (int[] bad : new int[][] {{-1, 20}, {0, 0}, {0, -5}, {0, 101}})
        {
            assertThatThrownBy(() -> auditLogService.getAuditLogs(7, bad[0], bad[1]))
                    .as("page=%d, size=%d", bad[0], bad[1])
                    .isInstanceOfSatisfying(DomainException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        }
        // 경계: 크기 1과 100은 받는다.
        assertThat(auditLogService.getAuditLogs(7, 0, 1).getSize()).isEqualTo(1);
        assertThat(auditLogService.getAuditLogs(7, 0, 100).getSize()).isEqualTo(100);
    }
}
