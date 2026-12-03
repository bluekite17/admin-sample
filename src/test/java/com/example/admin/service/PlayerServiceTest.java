package com.example.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/service-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PlayerService.class, FixedClockConfig.class})
class PlayerServiceTest
{
    private static final Instant AT = Instant.parse("2026-11-01T00:00:00Z");

    @Autowired
    private PlayerService playerService;

    @Autowired
    private PlayerRepository playerRepository;

    @Test
    @DisplayName("있는 플레이어는 도메인 모델로 돌려준다")
    void returnsPlayer()
    {
        Player saved = new Player(5, "hero", PlayerStatus.LOCKED, 300, AT, AT);
        playerRepository.saveAndFlush(PlayerEntity.from(saved));

        assertThat(playerService.getPlayer(5)).isEqualTo(saved);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("1보다 작은 ID는 조회하지 않고 입력 오류가 난다")
    void nonPositiveIdIsInvalid(long playerId)
    {
        assertThatThrownBy(() -> playerService.getPlayer(playerId))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("없는 플레이어는 NOT_FOUND 도메인 예외가 난다")
    void missingPlayerIsNotFound()
    {
        assertThatThrownBy(() -> playerService.getPlayer(999))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND))
                .hasMessageContaining("999");
    }
}
