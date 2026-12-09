package com.example.admin.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class TokenStoreTest
{
    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");

    /** 테스트에서 시간을 원하는 만큼 앞으로 보낼 수 있는 시계. */
    private static final class MutableClock extends Clock
    {
        private Instant now = START;

        void advance(Duration duration)
        {
            now = now.plus(duration);
        }

        @Override
        public Instant instant()
        {
            return now;
        }

        @Override
        public ZoneOffset getZone()
        {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone)
        {
            return this;
        }
    }

    private final MutableClock clock = new MutableClock();
    // 만료 정책: 마지막 사용 후 30분, 발급 후 최대 8시간
    private final TokenStore store = new TokenStore(
            new TokenProperties(Duration.ofMinutes(30), Duration.ofHours(8)), clock);

    @Nested
    @DisplayName("발급")
    class Issue
    {
        @Test
        @DisplayName("발급한 토큰으로 운영자 ID를 알 수 있다")
        void issuedTokenAuthenticates()
        {
            IssuedToken issued = store.issue(7);

            assertThat(store.authenticate(issued.token())).contains(7L);
        }

        @Test
        @DisplayName("토큰은 URL에 안전한 43글자 문자열이고 발급할 때마다 다르다")
        void tokensAreRandomAndUrlSafe()
        {
            IssuedToken first = store.issue(1);
            IssuedToken second = store.issue(1);

            assertThat(first.token()).matches("[A-Za-z0-9_-]{43}");
            assertThat(first.token()).isNotEqualTo(second.token());
        }

        @Test
        @DisplayName("처음 만료 시각은 발급 시점에서 30분 뒤다")
        void initialExpiry()
        {
            assertThat(store.issue(1).expiresAt()).isEqualTo(START.plus(Duration.ofMinutes(30)));
        }

        @Test
        @DisplayName("같은 운영자가 다시 로그인하면 이전 토큰은 폐기되고 새 토큰만 유효하다")
        void reloginRevokesPreviousToken()
        {
            IssuedToken first = store.issue(1);
            IssuedToken second = store.issue(1);

            assertThat(store.authenticate(first.token())).isEmpty();
            assertThat(store.authenticate(second.token())).contains(1L);
        }

        @Test
        @DisplayName("다른 운영자가 로그인해도 기존 토큰은 그대로 유효하다")
        void otherOperatorsAreNotAffectedByIssue()
        {
            IssuedToken first = store.issue(1);
            IssuedToken other = store.issue(2);

            assertThat(store.authenticate(first.token())).contains(1L);
            assertThat(store.authenticate(other.token())).contains(2L);
        }

        @Test
        @DisplayName("서버에는 토큰 원본이 아니라 해시만 저장된다")
        void onlyHashesAreStored()
        {
            IssuedToken issued = store.issue(1);

            @SuppressWarnings("unchecked")
            Map<String, ?> entries = (Map<String, ?>) ReflectionTestUtils.getField(store, "entries");
            assertThat(entries).hasSize(1);
            assertThat(entries.keySet()).doesNotContain(issued.token());
            assertThat(entries.keySet().iterator().next()).matches("[0-9a-f]{64}");
        }

        @Test
        @DisplayName("토큰의 toString에는 토큰 값이 나오지 않는다")
        void tokenIsNotPrinted()
        {
            IssuedToken issued = store.issue(1);

            assertThat(issued.toString()).doesNotContain(issued.token());
        }
    }

    @Nested
    @DisplayName("확인")
    class Authenticate
    {
        @Test
        @DisplayName("모르는 토큰과 비어 있는 토큰은 인증되지 않는다")
        void unknownTokens()
        {
            IssuedToken issued = store.issue(1);

            assertThat(store.authenticate("unknown")).isEmpty();
            assertThat(store.authenticate(issued.token() + "x")).isEmpty();
            assertThat(store.authenticate("")).isEmpty();
            assertThat(store.authenticate("   ")).isEmpty();
            assertThat(store.authenticate(null)).isEmpty();
        }

        @Test
        @DisplayName("쓰지 않고 30분이 되면 만료된다")
        void expiresWhenIdle()
        {
            IssuedToken issued = store.issue(1);

            clock.advance(Duration.ofMinutes(29).plusSeconds(59));
            assertThat(store.authenticate(issued.token())).contains(1L);
        }

        @Test
        @DisplayName("만료 시각이 되는 순간부터 쓸 수 없다")
        void expiresAtTheBoundary()
        {
            IssuedToken issued = store.issue(1);

            clock.advance(Duration.ofMinutes(30));

            assertThat(store.authenticate(issued.token())).isEmpty();
        }

        @Test
        @DisplayName("쓸 때마다 만료가 30분 뒤로 밀린다")
        void usageExtendsExpiry()
        {
            IssuedToken issued = store.issue(1);

            // 20분마다 쓰면 총 100분이 지나도 계속 유효하다.
            for (int i = 0; i < 5; i++)
            {
                clock.advance(Duration.ofMinutes(20));
                assertThat(store.authenticate(issued.token())).contains(1L);
            }
        }

        @Test
        @DisplayName("만료된 토큰은 다시 쓸 수 없다")
        void expiredTokenStaysExpired()
        {
            IssuedToken issued = store.issue(1);
            clock.advance(Duration.ofMinutes(31));

            assertThat(store.authenticate(issued.token())).isEmpty();
            assertThat(store.authenticate(issued.token())).isEmpty();
        }

        @Test
        @DisplayName("계속 써도 발급 후 8시간이 지나면 만료된다")
        void absoluteLifetime()
        {
            IssuedToken issued = store.issue(1);

            // 20분마다 7시간 40분까지 쓴다.
            for (int i = 0; i < 23; i++)
            {
                clock.advance(Duration.ofMinutes(20));
                assertThat(store.authenticate(issued.token())).contains(1L);
            }

            // 8시간이 되는 순간 쓰고 있었어도 끝난다.
            clock.advance(Duration.ofMinutes(20));
            assertThat(store.authenticate(issued.token())).isEmpty();
        }

        @Test
        @DisplayName("연장된 만료도 발급 후 최대 시간을 넘지 않는다")
        void extensionIsCappedByMaxLifetime()
        {
            // 상한이 눈에 띄도록 짧게: 마지막 사용 후 30분, 발급 후 최대 40분
            TokenStore shortLived = new TokenStore(
                    new TokenProperties(Duration.ofMinutes(30), Duration.ofMinutes(40)), clock);
            IssuedToken issued = shortLived.issue(1);

            // 20분에 쓰면 30분을 더한 50분이 아니라 상한인 40분까지만 연장된다.
            clock.advance(Duration.ofMinutes(20));
            assertThat(shortLived.authenticate(issued.token())).contains(1L);

            clock.advance(Duration.ofMinutes(19));
            assertThat(shortLived.authenticate(issued.token())).contains(1L);

            clock.advance(Duration.ofMinutes(1));
            assertThat(shortLived.authenticate(issued.token())).isEmpty();
        }
    }

    @Nested
    @DisplayName("정리")
    class Cleanup
    {
        @Test
        @DisplayName("새 토큰을 발급할 때 만료된 토큰은 저장소에서 치워진다")
        void expiredTokensArePurgedOnIssue()
        {
            store.issue(1);
            store.issue(2);
            clock.advance(Duration.ofMinutes(31));

            store.issue(3);

            @SuppressWarnings("unchecked")
            Map<String, ?> entries = (Map<String, ?>) ReflectionTestUtils.getField(store, "entries");
            assertThat(entries).hasSize(1);
        }
    }

    @Nested
    @DisplayName("폐기(로그아웃)")
    class Revoke
    {
        @Test
        @DisplayName("폐기한 토큰은 만료 전이어도 더 이상 쓸 수 없다")
        void revokedTokenIsRejected()
        {
            IssuedToken issued = store.issue(1);

            store.revoke(issued.token());

            assertThat(store.authenticate(issued.token())).isEmpty();
        }

        @Test
        @DisplayName("다른 운영자의 토큰은 그대로 유효하다")
        void otherOperatorsTokensSurvive()
        {
            IssuedToken first = store.issue(1);
            IssuedToken other = store.issue(2);

            store.revoke(first.token());

            assertThat(store.authenticate(first.token())).isEmpty();
            assertThat(store.authenticate(other.token())).contains(2L);
        }

        @Test
        @DisplayName("없는 토큰, 이미 폐기한 토큰, 빈 값을 폐기해도 오류 없이 넘어간다")
        void revokeIsIdempotent()
        {
            IssuedToken issued = store.issue(1);

            store.revoke(issued.token());
            store.revoke(issued.token());
            store.revoke("unknown-token");
            store.revoke("");
            store.revoke(null);

            assertThat(store.authenticate(issued.token())).isEmpty();
        }
    }
}
