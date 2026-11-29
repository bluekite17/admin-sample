package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

// DevPlayerSeeder는 dev 프로파일에서만 빈이 되므로, 테스트에서도 dev를 켜 준다.
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/seeder-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("dev")
@Import(DevPlayerSeeder.class)
class DevPlayerSeederTest
{
    @Autowired
    private DevPlayerSeeder seeder;

    @Autowired
    private PlayerRepository playerRepository;

    // dev 프로파일이 켜진 채로 컨텍스트가 뜨면 ApplicationRunner가 이미 한 번 실행되어 데이터가 들어 있다.
    // 테스트마다 비우고 시작한다. 이 삭제는 테스트 트랜잭션 안이라 테스트가 끝나면 되돌려진다.
    @BeforeEach
    void emptyPlayers()
    {
        playerRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("빈 DB에는 가상 플레이어가 모두 들어간다")
    void seedsIntoEmptyDatabase()
    {
        int inserted = seeder.seed();

        assertThat(inserted).isEqualTo(12);
        assertThat(playerRepository.count()).isEqualTo(12);
    }

    @Test
    @DisplayName("다시 실행해도 중복으로 넣지 않는다")
    void secondRunInsertsNothing()
    {
        seeder.seed();

        assertThat(seeder.seed()).isZero();
        assertThat(playerRepository.count()).isEqualTo(12);
    }

    @Test
    @DisplayName("이미 있는 ID는 건드리지 않고 나머지만 채운다")
    void existingPlayerIsKept()
    {
        Instant at = Instant.parse("2026-11-01T00:00:00Z");
        playerRepository.saveAndFlush(
                PlayerEntity.from(new Player(1, "직접만든이름", PlayerStatus.LOCKED, 7, at, at)));

        int inserted = seeder.seed();

        assertThat(inserted).isEqualTo(11);
        Player kept = playerRepository.findById(1L).orElseThrow().toDomain();
        assertThat(kept.nickname()).isEqualTo("직접만든이름");
        assertThat(kept.gems()).isEqualTo(7);
    }

    @Test
    @DisplayName("가상 플레이어는 도메인 규칙을 지키고 두 상태가 모두 섞여 있다")
    void samplesAreValidAndMixed()
    {
        seeder.seed();

        var players = playerRepository.findAll().stream().map(PlayerEntity::toDomain).toList();
        assertThat(players).extracting(Player::status).contains(PlayerStatus.ACTIVE, PlayerStatus.LOCKED);
        assertThat(players).extracting(Player::nickname).doesNotHaveDuplicates();
    }
}
