package com.example.admin.security;

import java.time.Instant;

/**
 * 방금 발급한 토큰. 원본 토큰은 이 순간에만 알 수 있고 서버에는 해시만 남으므로,
 * 호출한 쪽이 응답으로 한 번 내려 주고 나면 서버는 다시 알려 줄 수 없다.
 *
 * @param token 클라이언트가 Authorization: Bearer 헤더에 담아 보낼 값
 * @param expiresAt 지금 시점의 만료 시각(쓸 때마다 연장될 수 있다)
 */
public record IssuedToken(String token, Instant expiresAt)
{
    // record의 기본 toString은 모든 필드를 출력하므로, 로그에 토큰이 남지 않도록 재정의한다.
    @Override
    public String toString()
    {
        return "IssuedToken[expiresAt=" + expiresAt + "]";
    }
}
