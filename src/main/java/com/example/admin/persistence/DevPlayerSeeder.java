package com.example.admin.persistence;

import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 개발 프로파일(dev)에서만 앱이 시작될 때 가상 플레이어를 넣는다.
 * 이미 있는 ID는 건너뛰므로 여러 번 시작해도 기존 데이터를 덮어쓰지 않는다.
 * 모든 이름과 수치는 이 샘플을 위해 지어낸 값이다.
 */
@Component
@Profile("dev")
public class DevPlayerSeeder implements ApplicationRunner
{
    // 시각을 고정해 두면 시작할 때마다 같은 데이터가 들어가고 테스트도 흔들리지 않는다.
    private static final Instant BASE = Instant.parse("2026-10-01T00:00:00Z");

    private static final List<Player> SAMPLES = List.of(
            sample(1, "별빛사냥꾼", PlayerStatus.ACTIVE, 1200, 0),
            sample(2, "달토끼", PlayerStatus.ACTIVE, 350, 1),
            sample(3, "SilentFox", PlayerStatus.ACTIVE, 0, 2),
            sample(4, "붉은망토", PlayerStatus.LOCKED, 8800, 3),
            sample(5, "NightOwl", PlayerStatus.ACTIVE, 42, 4),
            sample(6, "구름여행자", PlayerStatus.ACTIVE, 15000, 5),
            sample(7, "IronLeaf", PlayerStatus.LOCKED, 560, 6),
            sample(8, "초록고래", PlayerStatus.ACTIVE, 2300, 7),
            sample(9, "PixelFox", PlayerStatus.ACTIVE, 99, 8),
            sample(10, "새벽안개", PlayerStatus.ACTIVE, 730, 9),
            sample(11, "MoonWalker", PlayerStatus.ACTIVE, 4100, 10),
            sample(12, "바람의노래", PlayerStatus.LOCKED, 0, 11));

    private final PlayerRepository playerRepository;

    public DevPlayerSeeder(PlayerRepository playerRepository)
    {
        this.playerRepository = playerRepository;
    }

    private static Player sample(long id, String nickname, PlayerStatus status, long gems, int daysAfterBase)
    {
        Instant created = BASE.plusSeconds(daysAfterBase * 86_400L);
        return new Player(id, nickname, status, gems, created, created);
    }

    @Override
    public void run(ApplicationArguments args)
    {
        seed();
    }

    /** 아직 없는 플레이어만 저장하고, 새로 넣은 수를 돌려준다. */
    public int seed()
    {
        Set<Long> existing = playerRepository.findAllById(SAMPLES.stream().map(Player::id).toList())
                .stream()
                .map(entity -> entity.toDomain().id())
                .collect(Collectors.toSet());

        List<PlayerEntity> missing = SAMPLES.stream()
                .filter(player -> !existing.contains(player.id()))
                .map(PlayerEntity::from)
                .toList();

        playerRepository.saveAll(missing);
        return missing.size();
    }
}
