package com.example.admin.domain.model;

import static com.example.admin.domain.DomainAssertions.assertInvalidInput;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlayerTest
{
    private static final Instant CREATED = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-02T00:00:00Z");

    // 이모지는 char 2개로 표현되므로 코드 포인트 기준 글자 수 검증에 쓴다.
    private static final String EMOJI = "😀";

    private static Player player(String nickname)
    {
        return new Player(1, nickname, PlayerStatus.ACTIVE, 100, CREATED, CREATED);
    }

    @Test
    @DisplayName("올바른 값으로 플레이어를 만들 수 있다")
    void createsWithValidValues()
    {
        Player player = player("hero");

        assertThat(player.nickname()).isEqualTo("hero");
        assertThat(player.status()).isEqualTo(PlayerStatus.ACTIVE);
        assertThat(player.gems()).isEqualTo(100);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("id는 양수여야 한다")
    void rejectsNonPositiveId(long id)
    {
        assertInvalidInput(() -> new Player(id, "hero", PlayerStatus.ACTIVE, 0, CREATED, CREATED));
    }

    @Test
    @DisplayName("닉네임 앞뒤 공백은 제거된다")
    void stripsNickname()
    {
        assertThat(player("  hero  ").nickname()).isEqualTo("hero");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("닉네임은 비어 있을 수 없다")
    void rejectsBlankNickname(String nickname)
    {
        assertInvalidInput(() -> player(nickname));
    }

    @Test
    @DisplayName("닉네임은 null일 수 없다")
    void rejectsNullNickname()
    {
        assertInvalidInput(() -> player(null));
    }

    @Test
    @DisplayName("닉네임은 20글자까지 허용하고 21글자는 거부한다")
    void nicknameLengthBoundary()
    {
        assertThat(player("a".repeat(20)).nickname()).hasSize(20);
        assertInvalidInput(() -> player("a".repeat(21)));
    }

    @Test
    @DisplayName("공백을 제거한 뒤의 글자 수로 길이를 센다")
    void nicknameLengthIgnoresSurroundingSpaces()
    {
        assertThat(player(" " + "a".repeat(20) + " ").nickname()).hasSize(20);
    }

    @Test
    @DisplayName("이모지는 한 글자로 센다")
    void emojiCountsAsOneCharacter()
    {
        assertThat(player(EMOJI.repeat(20)).nickname().codePointCount(0, EMOJI.repeat(20).length()))
                .isEqualTo(20);
        assertInvalidInput(() -> player(EMOJI.repeat(21)));
    }

    @Test
    @DisplayName("status는 null일 수 없다")
    void rejectsNullStatus()
    {
        assertInvalidInput(() -> new Player(1, "hero", null, 0, CREATED, CREATED));
    }

    @Test
    @DisplayName("gems는 0 이상이어야 한다")
    void gemsMustNotBeNegative()
    {
        assertThat(new Player(1, "hero", PlayerStatus.ACTIVE, 0, CREATED, CREATED).gems()).isZero();
        assertInvalidInput(() -> new Player(1, "hero", PlayerStatus.ACTIVE, -1, CREATED, CREATED));
    }

    @Test
    @DisplayName("createdAt과 updatedAt은 null일 수 없다")
    void rejectsNullTimestamps()
    {
        assertInvalidInput(() -> new Player(1, "hero", PlayerStatus.ACTIVE, 0, null, CREATED));
        assertInvalidInput(() -> new Player(1, "hero", PlayerStatus.ACTIVE, 0, CREATED, null));
    }

    @Test
    @DisplayName("updatedAt은 createdAt보다 앞설 수 없다")
    void updatedAtMustNotBeBeforeCreatedAt()
    {
        assertInvalidInput(() -> new Player(1, "hero", PlayerStatus.ACTIVE, 0, LATER, CREATED));
        assertThat(new Player(1, "hero", PlayerStatus.ACTIVE, 0, CREATED, CREATED)).isNotNull();
    }

    @Test
    @DisplayName("withNickname은 닉네임과 수정 시각만 바꾼 새 객체를 돌려주고 원본은 그대로다")
    void withNicknameReturnsNewPlayer()
    {
        Player original = new Player(1, "hero", PlayerStatus.LOCKED, 500, CREATED, CREATED);

        Player changed = original.withNickname("legend", LATER);

        assertThat(changed.nickname()).isEqualTo("legend");
        assertThat(changed.updatedAt()).isEqualTo(LATER);
        assertThat(changed.id()).isEqualTo(original.id());
        assertThat(changed.status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(changed.gems()).isEqualTo(500);
        assertThat(changed.createdAt()).isEqualTo(CREATED);
        assertThat(original.nickname()).isEqualTo("hero");
        assertThat(original.updatedAt()).isEqualTo(CREATED);
    }

    @Test
    @DisplayName("withNickname도 닉네임 규칙을 적용한다")
    void withNicknameValidatesNickname()
    {
        Player original = player("hero");

        assertInvalidInput(() -> original.withNickname(" ", LATER));
        assertInvalidInput(() -> original.withNickname("a".repeat(21), LATER));
    }
}
