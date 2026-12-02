package com.example.admin;

/**
 * 테스트가 만드는 운영자 계정의 암호. 테스트 DB(target 아래)에 BCrypt 해시로만 들어가는 가짜 값이다.
 * 여러 테스트가 같은 값을 쓰도록 한곳에 둔다.
 */
public final class TestCredentials
{
    public static final String PASSWORD = "test-password";

    private TestCredentials()
    {
    }
}
