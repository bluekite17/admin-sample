package com.example.admin.api;

/**
 * 로그인 요청 본문. 값이 비었거나 형식이 맞는지는 AuthService가 검사한다.
 */
public record LoginRequest(String loginId, String password)
{
    // record의 기본 toString은 모든 필드를 출력하므로, 로그에 암호가 남지 않도록 재정의한다.
    @Override
    public String toString()
    {
        return "LoginRequest[loginId=" + loginId + "]";
    }
}
