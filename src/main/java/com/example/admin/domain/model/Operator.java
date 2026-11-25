package com.example.admin.domain.model;

/**
 * 운영 도구에 로그인하는 운영자. 암호는 평문이 아닌 해시만 가진다.
 */
public record Operator(
        long id,
        String loginId,
        String passwordHash,
        boolean active,
        OperatorLevel level)
{
    // compact 생성자: 필드 대입 전에 실행되며, 검증에 실패하면 객체가 만들어지지 않는다.
    public Operator
    {
        Checks.positive(id, "id");
        Checks.notBlank(loginId, "loginId");
        Checks.notBlank(passwordHash, "passwordHash");
        Checks.notNull(level, "level");
    }

    // record의 기본 toString은 모든 필드를 출력하므로, 로그에 암호 해시가 남지 않도록 재정의한다.
    @Override
    public String toString()
    {
        return "Operator[id=" + id + ", loginId=" + loginId + ", active=" + active + ", level=" + level + "]";
    }
}
