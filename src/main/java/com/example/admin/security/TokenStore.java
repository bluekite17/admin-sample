package com.example.admin.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 로그인 토큰을 발급하고 확인하는 서버 메모리 저장소.
 *
 * <ul>
 *   <li>토큰은 임의의 32바이트이고, 서버에는 원본이 아니라 SHA-256 해시만 저장한다. 메모리가 노출되어도
 *       저장된 값으로는 토큰을 쓸 수 없다. 토큰은 이미 예측할 수 없는 값이라 암호처럼 느린 해시(BCrypt)는
 *       필요 없고, 요청마다 쓰이므로 빠른 해시가 맞다.
 *   <li>만료는 두 가지다. 마지막 사용 후 idleTimeout이 지나거나, 발급 후 maxLifetime이 지나면 만료된다.
 *       쓸 때마다 만료가 idleTimeout 뒤로 밀리지만 발급 후 maxLifetime을 넘길 수는 없다.
 *   <li>운영자당 유효한 토큰은 하나다. 다시 로그인하면 기존 토큰은 폐기되고, 로그아웃하면 그 토큰이 바로 폐기된다(revoke).
 *   <li>저장소가 메모리라서 서버를 다시 시작하면 모든 토큰이 사라지고(다시 로그인해야 한다),
 *       서버를 여러 대로 늘리면 서로의 토큰을 알지 못한다. 한 대로 도는 샘플에는 충분하다.
 * </ul>
 */
@Component
public class TokenStore
{
    private static final int TOKEN_BYTES = 32;

    private record Entry(long operatorId, Instant issuedAt, Instant expiresAt)
    {
    }

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final TokenProperties properties;
    private final Clock clock;

    public TokenStore(TokenProperties properties, Clock clock)
    {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * 운영자에게 새 토큰을 발급한다. 운영자당 유효한 토큰은 하나라서, 같은 운영자의 기존 토큰은 이때 폐기된다
     * (다시 로그인하면 이전에 받은 토큰은 쓸 수 없다). 두 로그인이 동시에 와도 하나만 남도록 동기화한다.
     */
    public synchronized IssuedToken issue(long operatorId)
    {
        Instant now = clock.instant();
        // 같은 운영자의 기존 토큰을 폐기하고, 만료된 토큰이 쓰이지 않은 채 쌓이지 않도록 함께 치운다.
        entries.values().removeIf(entry -> entry.operatorId() == operatorId || isExpired(entry, now));

        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Entry entry = new Entry(operatorId, now, expiryFor(now, now));
        entries.put(hash(token), entry);
        return new IssuedToken(token, entry.expiresAt());
    }

    /**
     * 토큰이 유효하면 운영자 ID를 돌려주고 만료를 연장한다. 모르는 토큰이거나 만료되었으면 비어 있다.
     * 만료된 토큰은 이때 함께 지운다.
     */
    public Optional<Long> authenticate(String token)
    {
        if (token == null || token.isBlank())
        {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Entry updated = entries.computeIfPresent(hash(token), (key, entry) ->
                isExpired(entry, now)
                        ? null
                        : new Entry(entry.operatorId(), entry.issuedAt(), expiryFor(entry.issuedAt(), now)));
        return Optional.ofNullable(updated).map(Entry::operatorId);
    }

    /**
     * 토큰을 바로 폐기한다(로그아웃). 폐기한 토큰은 만료 시각과 상관없이 더 이상 쓸 수 없다.
     * 이미 없거나 만료된 토큰이어도 오류 없이 넘어간다(여러 번 불러도 결과가 같다).
     */
    public void revoke(String token)
    {
        if (token == null || token.isBlank())
        {
            return;
        }
        entries.remove(hash(token));
    }

    private static boolean isExpired(Entry entry, Instant now)
    {
        return !now.isBefore(entry.expiresAt());
    }

    /** 지금부터 idleTimeout 뒤까지로 하되, 발급 후 maxLifetime을 넘기지 않는다. */
    private Instant expiryFor(Instant issuedAt, Instant now)
    {
        Instant idleExpiry = now.plus(properties.idleTimeout());
        Instant hardLimit = issuedAt.plus(properties.maxLifetime());
        return idleExpiry.isBefore(hardLimit) ? idleExpiry : hardLimit;
    }

    private static String hash(String token)
    {
        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        }
        catch (NoSuchAlgorithmException e)
        {
            // 모든 JVM이 SHA-256을 제공하므로 일어나지 않는다.
            throw new IllegalStateException(e);
        }
    }
}
