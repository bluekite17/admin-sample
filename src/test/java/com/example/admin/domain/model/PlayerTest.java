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

    // 한자 확장 영역의 글자로 char 2개로 표현되지만 문자(\p{L})라 허용된다. 코드 포인트 기준 글자 수 검증에 쓴다.
    private static final String SUPPLEMENTARY_LETTER = "𠀀";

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
    @DisplayName("char 2개로 표현되는 글자도 한 글자로 센다")
    void supplementaryLetterCountsAsOneCharacter()
    {
        assertThat(player(SUPPLEMENTARY_LETTER.repeat(20)).nickname()
                .codePointCount(0, SUPPLEMENTARY_LETTER.repeat(20).length()))
                .isEqualTo(20);
        assertInvalidInput(() -> player(SUPPLEMENTARY_LETTER.repeat(21)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hero", "Hero01", "hero_01", "_hero_", "별빛_사냥꾼", "플레이어123", "x"})
    @DisplayName("문자, 숫자, 밑줄로만 이루어진 닉네임은 허용한다")
    void allowsLettersDigitsAndUnderscore(String nickname)
    {
        assertThat(player(nickname).nickname()).isEqualTo(nickname);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "he ro", "hero-1", "hero.1", "hero!", "100%", "a@b", "a#b", "a$b", "a&b", "a*b",
            "a'b", "a\"b", "<b>", "a;b", "a/b", "a\\b", "a+b", "a=b", "a,b", "a\tb", "a\nb",
            "😀", "hero😀", "별빛★", "(hero)"})
    @DisplayName("공백과 밑줄 이외의 특수문자, 이모지가 들어 있으면 거부한다")
    void rejectsSpecialCharacters(String nickname)
    {
        assertInvalidInput(() -> player(nickname));
    }

    @Test
    @DisplayName("withNickname도 허용하지 않는 문자를 거부한다")
    void withNicknameRejectsSpecialCharacters()
    {
        assertInvalidInput(() -> player("hero").withNickname("he!ro", LATER));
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

    @Test
    @DisplayName("상태만 바꾸면 수정 시각이 갱신되고 나머지는 그대로이다")
    void withStatusChangesOnlyStatus()
    {
        Player updated = player("hero").withStatus(PlayerStatus.LOCKED, LATER);

        assertThat(updated.status()).isEqualTo(PlayerStatus.LOCKED);
        assertThat(updated.updatedAt()).isEqualTo(LATER);
        assertThat(updated.nickname()).isEqualTo("hero");
        assertThat(updated.gems()).isEqualTo(100);
        assertThat(updated.createdAt()).isEqualTo(CREATED);
    }

    @Test
    @DisplayName("재화를 늘리거나 줄이면 수정 시각이 갱신되고 나머지는 그대로이다")
    void withGemsAdjusted()
    {
        Player increased = player("hero").withGemsAdjusted(50, LATER);
        Player decreased = player("hero").withGemsAdjusted(-30, LATER);

        assertThat(increased.gems()).isEqualTo(150);
        assertThat(decreased.gems()).isEqualTo(70);
        assertThat(decreased.updatedAt()).isEqualTo(LATER);
        assertThat(decreased.status()).isEqualTo(PlayerStatus.ACTIVE);
    }

    @Test
    @DisplayName("재화를 정확히 0까지 줄일 수 있지만 음수가 되면 거부한다")
    void gemsCannotGoNegative()
    {
        assertThat(player("hero").withGemsAdjusted(-100, LATER).gems()).isZero();
        assertInvalidInput(() -> player("hero").withGemsAdjusted(-101, LATER));
    }

    @Test
    @DisplayName("재화가 long 범위를 넘으면 거부한다")
    void gemsOverflowIsRejected()
    {
        Player rich = new Player(1, "hero", PlayerStatus.ACTIVE, Long.MAX_VALUE, CREATED, CREATED);

        assertInvalidInput(() -> rich.withGemsAdjusted(1, LATER));
    }
}
