package com.example.admin.domain.model;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * 운영자가 관리하는 가상의 플레이어. {@code gems}는 가상의 현금성 재화 잔액이다.
 * record는 불변이므로 값을 바꿀 때는 수정된 새 객체를 반환한다.
 */
public record Player(
        long id,
        String nickname,
        PlayerStatus status,
        long gems,
        Instant createdAt,
        Instant updatedAt)
{
    public static final int NICKNAME_MAX_LENGTH = 20;

    // 보수적으로 문자(\p{L}: 한글과 영문 등), 숫자(\p{Nd}), 밑줄(_)만 허용한다.
    // 공백, 이모지, 그 밖의 특수문자는 모두 거부하므로 %, !, 따옴표, 꺾쇠 같은 문자가 닉네임에 들어오지 못한다.
    private static final Pattern NICKNAME_PATTERN = Pattern.compile("[\\p{L}\\p{Nd}_]+");

    public Player
    {
        Preconditions.positive(id, "id");
        nickname = validNickname(nickname); // compact 생성자에서는 매개변수를 다시 대입해 값을 정규화할 수 있다.
        Preconditions.notNull(status, "status");
        Preconditions.notNegative(gems, "gems");
        Preconditions.notNull(createdAt, "createdAt");
        Preconditions.notNull(updatedAt, "updatedAt");

        if (updatedAt.isBefore(createdAt))
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "updatedAt must not be before createdAt");
        }
    }

    /** 닉네임만 바꾼 새 Player를 반환한다. 잠금 상태와 재화는 이 메서드로 바꿀 수 없다. */
    public Player withNickname(String newNickname, Instant now)
    {
        return new Player(id, newNickname, status, gems, createdAt, now);
    }

    /** 상태만 바꾼 새 Player를 반환한다. 승인된 상태 변경을 적용할 때 쓴다. */
    public Player withStatus(PlayerStatus newStatus, Instant now)
    {
        return new Player(id, nickname, newStatus, gems, createdAt, now);
    }

    /**
     * 재화를 증감한 새 Player를 반환한다. 승인된 재화 증감을 적용할 때 쓴다.
     * 결과가 음수가 되거나 long 범위를 넘으면 INVALID_INPUT이다.
     */
    public Player withGemsAdjusted(long delta, Instant now)
    {
        long adjusted;
        try
        {
            adjusted = Math.addExact(gems, delta);
        }
        catch (ArithmeticException e)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "gems adjustment is out of range");
        }
        if (adjusted < 0)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "gems must not become negative");
        }
        return new Player(id, nickname, status, adjusted, createdAt, now);
    }

    private static String validNickname(String value)
    {
        String stripped = Preconditions.notBlank(value, "nickname").strip();
        // 일부 한자처럼 char 2개로 표현되는 문자도 한 글자로 세기 위해 코드 포인트 기준으로 센다.
        if (stripped.codePointCount(0, stripped.length()) > NICKNAME_MAX_LENGTH)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT,
                    "nickname must be at most " + NICKNAME_MAX_LENGTH + " characters");
        }
        if (!NICKNAME_PATTERN.matcher(stripped).matches())
        {
            throw new DomainException(ErrorCode.INVALID_INPUT,
                    "nickname may contain only letters, digits and underscore");
        }
        return stripped;
    }
}
