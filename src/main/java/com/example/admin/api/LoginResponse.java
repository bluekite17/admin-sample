package com.example.admin.api;

import com.example.admin.security.IssuedToken;
import java.time.Instant;

/**
 * 로그인 응답. 이후 요청에는 {@code Authorization: Bearer <accessToken>} 헤더를 붙인다.
 *
 * @param expiresAt 지금 시점의 만료 시각. 토큰을 쓸 때마다 연장될 수 있다.
 */
public record LoginResponse(String accessToken, String tokenType, Instant expiresAt)
{
    public static LoginResponse from(IssuedToken issued)
    {
        return new LoginResponse(issued.token(), "Bearer", issued.expiresAt());
    }

    // record의 기본 toString은 모든 필드를 출력하므로, 로그에 토큰이 남지 않도록 재정의한다.
    @Override
    public String toString()
    {
        return "LoginResponse[tokenType=" + tokenType + ", expiresAt=" + expiresAt + "]";
    }
}
