package com.example.admin.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 로그인 토큰의 만료 정책. application.properties의 app.auth.token.* 값으로 바꿀 수 있다.
 *
 * @param idleTimeout 마지막으로 쓴 뒤 이 시간이 지나면 만료된다. 쓸 때마다 이만큼씩 다시 연장된다.
 * @param maxLifetime 발급 후 이 시간이 지나면 계속 쓰고 있어도 무조건 만료된다.
 */
@ConfigurationProperties(prefix = "app.auth.token")
public record TokenProperties(
        @DefaultValue("30m") Duration idleTimeout,
        @DefaultValue("8h") Duration maxLifetime)
{
    public TokenProperties
    {
        if (idleTimeout.isZero() || idleTimeout.isNegative())
        {
            throw new IllegalArgumentException("app.auth.token.idle-timeout must be positive");
        }
        if (maxLifetime.compareTo(idleTimeout) < 0)
        {
            throw new IllegalArgumentException("app.auth.token.max-lifetime must not be shorter than idle-timeout");
        }
    }
}
