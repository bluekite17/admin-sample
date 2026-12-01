package com.example.admin.service;

import static com.example.admin.domain.model.PlayerStatus.ACTIVE;
import static com.example.admin.domain.model.PlayerStatus.LOCKED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import java.time.Instant;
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

/**
 * 플레이어 목록 검색과 페이지 조회를 실제 SQLite에서 확인한다.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/search-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PlayerService.class)
class PlayerSearchTest
{
    private static final Instant AT = Instant.parse("2026-11-01T00:00:00Z");

    @Autowired
    private PlayerService playerService;

    @Autowired
    private PlayerRepository playerRepository;

    // id 1~6. 닉네임 일부 일치, 대소문자, 와일드카드 문자, 상태 조합을 확인하기 위한 데이터다.
    @BeforeEach
    void saveSamples()
    {
        // dev 프로파일이 아니므로 시드는 없지만, 파일 DB라 앞선 테스트의 흔적이 남지 않게 비우고 시작한다.
        playerRepository.deleteAllInBatch();
        save(1, "SilentFox", ACTIVE);
        save(2, "silentOwl", LOCKED);
        save(3, "PixelFox", ACTIVE);
        save(4, "별빛사냥꾼", ACTIVE);
        save(5, "100%완료", LOCKED);
        save(6, "a_b", ACTIVE);
        playerRepository.flush();
    }

    private void save(long id, String nickname, PlayerStatus status)
    {
        playerRepository.save(PlayerEntity.from(new Player(id, nickname, status, 0, AT, AT)));
    }

    private static java.util.List<Long> ids(Page<Player> page)
    {
        return page.getContent().stream().map(Player::id).toList();
    }

    @Test
    @DisplayName("조건이 없으면 전체를 id 순서로 돌려준다")
    void noCondition()
    {
        Page<Player> result = playerService.searchPlayers(null, null, 0, 20);

        assertThat(ids(result)).containsExactly(1L, 2L, 3L, 4L, 5L, 6L);
        assertThat(result.getTotalElements()).isEqualTo(6);
    }

    @Test
    @DisplayName("닉네임은 일부만 맞아도 찾고 영문 대소문자는 구분하지 않는다")
    void nicknameContainsIgnoringCase()
    {
        assertThat(ids(playerService.searchPlayers("fox", null, 0, 20))).containsExactly(1L, 3L);
        assertThat(ids(playerService.searchPlayers("SILENT", null, 0, 20))).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("한글 닉네임도 일부로 찾는다")
    void koreanNickname()
    {
        assertThat(ids(playerService.searchPlayers("빛사냥", null, 0, 20))).containsExactly(4L);
    }

    @Test
    @DisplayName("상태로 걸러낸다")
    void statusFilter()
    {
        assertThat(ids(playerService.searchPlayers(null, LOCKED, 0, 20))).containsExactly(2L, 5L);
    }

    @Test
    @DisplayName("닉네임과 상태를 함께 주면 둘 다 맞는 것만 찾는다")
    void nicknameAndStatus()
    {
        assertThat(ids(playerService.searchPlayers("silent", LOCKED, 0, 20))).containsExactly(2L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("비어 있는 닉네임은 조건 없음으로 본다")
    void blankNicknameMeansNoCondition(String blank)
    {
        assertThat(playerService.searchPlayers(blank, null, 0, 20).getTotalElements()).isEqualTo(6);
    }

    @Test
    @DisplayName("% 와 _ 는 와일드카드가 아니라 글자 그대로 찾는다")
    void wildcardCharactersAreLiteral()
    {
        assertThat(ids(playerService.searchPlayers("%", null, 0, 20))).containsExactly(5L);
        assertThat(ids(playerService.searchPlayers("a_b", null, 0, 20))).containsExactly(6L);
        // 와일드카드로 해석됐다면 "a_b"가 "a" 다음 아무 글자 "b"와도 맞아 더 많이 찾았을 것이다.
        assertThat(ids(playerService.searchPlayers("_", null, 0, 20))).containsExactly(6L);
    }

    @Test
    @DisplayName("이스케이프 문자로 쓰는 ! 도 글자 그대로 찾는다")
    void escapeCharacterIsLiteral()
    {
        save(7, "wow!!", ACTIVE);
        save(8, "100!%", LOCKED);
        playerRepository.flush();

        assertThat(ids(playerService.searchPlayers("!", null, 0, 20))).containsExactly(7L, 8L);
        assertThat(ids(playerService.searchPlayers("!%", null, 0, 20))).containsExactly(8L);
    }

    @Test
    @DisplayName("닉네임 앞뒤 공백은 무시하고 찾는다")
    void nicknameIsStripped()
    {
        assertThat(ids(playerService.searchPlayers("  fox ", null, 0, 20))).containsExactly(1L, 3L);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    @DisplayName("size는 1과 100까지 허용한다")
    void sizeBoundariesAreAllowed(int size)
    {
        Page<Player> result = playerService.searchPlayers(null, null, 0, size);

        assertThat(result.getSize()).isEqualTo(size);
        assertThat(result.getTotalElements()).isEqualTo(6);
        assertThat(result.getTotalPages()).isEqualTo(size == 1 ? 6 : 1);
    }

    @Test
    @DisplayName("결과가 없으면 오류가 아니라 빈 목록이다")
    void emptyResult()
    {
        Page<Player> result = playerService.searchPlayers("없는이름", null, 0, 20);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
    }

    @Test
    @DisplayName("페이지를 나눠 id 순서대로 이어서 돌려준다")
    void paging()
    {
        Page<Player> first = playerService.searchPlayers(null, null, 0, 4);
        Page<Player> second = playerService.searchPlayers(null, null, 1, 4);

        assertThat(ids(first)).containsExactly(1L, 2L, 3L, 4L);
        assertThat(ids(second)).containsExactly(5L, 6L);
        assertThat(first.getTotalElements()).isEqualTo(6);
        assertThat(first.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("범위를 넘어선 페이지는 빈 목록이고 전체 개수는 그대로다")
    void pageBeyondEnd()
    {
        Page<Player> result = playerService.searchPlayers(null, null, 5, 4);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isEqualTo(6);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    @DisplayName("size가 1~100을 벗어나면 입력 오류다")
    void invalidSize(int size)
    {
        assertThatThrownBy(() -> playerService.searchPlayers(null, null, 0, size))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("page가 음수면 입력 오류다")
    void negativePage()
    {
        assertThatThrownBy(() -> playerService.searchPlayers(null, null, -1, 20))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
