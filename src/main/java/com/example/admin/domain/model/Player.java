package com.example.admin.domain.model;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import java.time.Instant;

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

    private static String validNickname(String value)
    {
        String stripped = Preconditions.notBlank(value, "nickname").strip();
        // 이모지처럼 char 2개로 표현되는 문자도 한 글자로 세기 위해 코드 포인트 기준으로 센다.
        if (stripped.codePointCount(0, stripped.length()) > NICKNAME_MAX_LENGTH)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT,
                    "nickname must be at most " + NICKNAME_MAX_LENGTH + " characters");
        }
        return stripped;
    }
}
