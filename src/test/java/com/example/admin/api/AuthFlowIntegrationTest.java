package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 로그인부터 토큰 사용, 만료, 권한 검사까지 이어지는 흐름을 실제 연결로 확인한다.
 * 시간은 시계를 직접 움직여서 만료를 기다리지 않고 확인한다.
 *
 * <p>개별 동작은 TokenStoreTest(만료 계산), MeApiIntegrationTest(토큰 인증),
 * ApiGroupAccessIntegrationTest(그룹별 403)에서 따로 확인한다. 여기서는 그것들이 HTTP로 이어졌을 때의 결과를 본다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/auth-flow-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class AuthFlowIntegrationTest
{
    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");

    /** 테스트가 시간을 앞으로 보낼 수 있는 시계. */
    static final class MutableClock extends Clock
    {
        private volatile Instant now = START;

        void reset()
        {
            now = START;
        }

        void advance(Duration duration)
        {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone()
        {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone)
        {
            return this;
        }

        @Override
        public Instant instant()
        {
            return now;
        }
    }

    @TestConfiguration
    static class ClockConfig
    {
        // 앱의 Clock 빈보다 우선하도록 @Primary로 둔다.
        @Bean
        @Primary
        MutableClock testClock()
        {
            return new MutableClock();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp()
    {
        clock.reset();
        operatorRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
    }

    private void save(long id, String loginId, OperatorLevel level)
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(id, loginId, passwordEncoder.encode(PASSWORD), level)));
    }

    private String login(String loginId) throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private int statusOf(MockHttpServletRequestBuilder request, String token) throws Exception
    {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    private int meStatus(String token) throws Exception
    {
        return statusOf(get("/api/me"), token);
    }

    @Test
    @DisplayName("쓰지 않고 30분이 지나면 토큰이 만료되어 401이다")
    void idleTokenExpires() throws Exception
    {
        String token = login("viewer01");
        assertThat(meStatus(token)).isEqualTo(200);

        clock.advance(Duration.ofMinutes(31));

        assertThat(meStatus(token)).isEqualTo(401);
        // 한 번 만료된 토큰은 시간이 더 지나지 않아도 계속 쓸 수 없다.
        assertThat(meStatus(token)).isEqualTo(401);
    }

    @Test
    @DisplayName("30분 안에 계속 쓰면 만료가 밀려서 처음 30분이 지나도 쓸 수 있다")
    void activityExtendsToken() throws Exception
    {
        String token = login("viewer01");

        for (int i = 0; i < 4; i++)
        {
            clock.advance(Duration.ofMinutes(25));
            assertThat(meStatus(token)).as("%d번째 사용", i + 1).isEqualTo(200);
        }
        // 처음 발급 후 100분이 지났지만 계속 써서 살아 있다.
        clock.advance(Duration.ofMinutes(31));
        assertThat(meStatus(token)).isEqualTo(401);
    }

    @Test
    @DisplayName("계속 써도 발급 후 8시간이 지나면 만료되어 401이다")
    void tokenExpiresAtMaxLifetime() throws Exception
    {
        String token = login("operator01");

        // 25분마다 쓰면 7시간 55분(19번)까지는 살아 있다.
        for (int i = 0; i < 19; i++)
        {
            clock.advance(Duration.ofMinutes(25));
            assertThat(meStatus(token)).as("%d번째 사용", i + 1).isEqualTo(200);
        }
        // 8시간 직전까지 썼어도, 8시간을 넘기면 계속 쓰던 토큰도 막힌다.
        clock.advance(Duration.ofMinutes(25));
        assertThat(meStatus(token)).isEqualTo(401);
    }

    @Test
    @DisplayName("만료된 뒤 다시 로그인하면 새 토큰으로 계속 쓸 수 있다")
    void relogin() throws Exception
    {
        String oldToken = login("viewer01");
        clock.advance(Duration.ofMinutes(31));
        assertThat(meStatus(oldToken)).isEqualTo(401);

        String newToken = login("viewer01");

        assertThat(newToken).isNotEqualTo(oldToken);
        assertThat(meStatus(newToken)).isEqualTo(200);
        assertThat(meStatus(oldToken)).isEqualTo(401);
    }

    @Test
    @DisplayName("같은 운영자가 다시 로그인하면 이전 토큰은 만료 전이어도 401이고 새 토큰만 쓸 수 있다")
    void reloginRevokesPreviousToken() throws Exception
    {
        String first = login("viewer01");
        clock.advance(Duration.ofMinutes(5));
        String second = login("viewer01");

        assertThat(meStatus(first)).isEqualTo(401);
        assertThat(meStatus(second)).isEqualTo(200);
    }

    @Test
    @DisplayName("다른 운영자가 로그인해도 기존 운영자의 토큰은 계속 쓸 수 있다")
    void otherOperatorLoginKeepsToken() throws Exception
    {
        String viewer = login("viewer01");
        login("operator01");

        assertThat(meStatus(viewer)).isEqualTo(200);
    }

    @Test
    @DisplayName("만료된 토큰의 401 응답은 토큰이 없을 때와 같아서 만료 여부를 구별할 수 없다")
    void expiredResponseEqualsNoToken() throws Exception
    {
        String token = login("viewer01");
        clock.advance(Duration.ofHours(1));

        // 요청 ID는 요청마다 달라야 하는 값이라 비교에서 뺀다. 나머지 본문이 같아야 한다.
        String expired = mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString().replaceAll(",\"requestId\":\"[^\"]*\"", "");
        String noToken = mockMvc.perform(get("/api/me")).andReturn().getResponse().getContentAsString()
                .replaceAll(",\"requestId\":\"[^\"]*\"", "");

        assertThat(expired).isEqualTo(noToken);
    }

    @Test
    @DisplayName("토큰을 쿼리 문자열이나 다른 헤더로 보내면 인증되지 않는다")
    void tokenOnlyAcceptedInAuthorizationHeader() throws Exception
    {
        String token = login("viewer01");

        // 쿼리 문자열의 토큰은 접근 로그와 브라우저 기록에 남을 수 있어 받지 않는다.
        assertThat(mockMvc.perform(get("/api/me").queryParam("access_token", token))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mockMvc.perform(get("/api/me").header("X-Access-Token", token))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    /**
     * 레벨별로 어떤 API를 쓸 수 있는지 한눈에 보는 표. PermissionPolicy를 다시 부르지 않고
     * 기대값을 직접 적어서, 정책이나 경로 규칙이 어긋나면 드러나게 한다.
     */
    @Test
    @DisplayName("레벨별 접근 표: 조회, 수정, 변경 이력")
    void accessMatrix() throws Exception
    {
        // 열: 플레이어 조회, 플레이어 수정, 변경 이력 조회. true면 접근 제어를 통과한다.
        record Row(String loginId, boolean read, boolean update, boolean auditLog)
        {
        }
        Row[] rows = {
                new Row("viewer01", true, false, true),
                new Row("operator01", true, true, true),
                new Row("supervisor01", true, true, true)
        };

        for (Row row : rows)
        {
            String token = login(row.loginId());
            assertThat(isAllowed(get("/api/players"), token)).as(row.loginId() + " 조회").isEqualTo(row.read());
            assertThat(isAllowed(put("/api/players/1"), token)).as(row.loginId() + " 수정").isEqualTo(row.update());
            assertThat(isAllowed(get("/api/players/1/audit-logs"), token))
                    .as(row.loginId() + " 변경 이력").isEqualTo(row.auditLog());
        }
    }

    /** 접근 제어를 통과했는지. 통과한 뒤 400이나 404가 나올 수 있으므로 401과 403이 아니면 통과로 본다. */
    private boolean isAllowed(MockHttpServletRequestBuilder request, String token) throws Exception
    {
        int status = statusOf(request, token);
        assertThat(status).isNotEqualTo(401);
        return status != 403;
    }

    @Test
    @DisplayName("로그인하지 않으면 어떤 API도 쓸 수 없다")
    void everythingNeedsLogin() throws Exception
    {
        MockHttpServletRequestBuilder[] requests = {
                get("/api/me"), get("/api/players"), get("/api/players/1"),
                put("/api/players/1"), get("/api/players/1/audit-logs")
        };
        for (MockHttpServletRequestBuilder request : requests)
        {
            assertThat(mockMvc.perform(request).andReturn().getResponse().getStatus()).isEqualTo(401);
        }
    }
}
