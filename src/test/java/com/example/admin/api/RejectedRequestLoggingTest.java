package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.model.Player;
import com.example.admin.domain.model.PlayerStatus;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.persistence.PlayerEntity;
import com.example.admin.persistence.PlayerRepository;
import com.example.admin.security.ProblemAccessDeniedHandler;
import com.example.admin.security.ProblemAuthenticationEntryPoint;
import com.example.admin.service.AuthService;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 거부된 요청이 서버 로그에 남는지, 그리고 토큰이나 요청 본문 같은 민감한 값은 남지 않는지 확인한다.
 * 401과 403은 Spring Security 필터에서, 그 밖의 오류는 GlobalExceptionHandler에서 로그를 남기므로
 * 두 경로를 모두 실제 요청으로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/rejected-log-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class RejectedRequestLoggingTest
{
    private static final Instant CREATED = Instant.parse("2026-10-01T00:00:00Z");

    private static final List<Class<?>> LOGGING_CLASSES = List.of(
            ProblemAuthenticationEntryPoint.class, ProblemAccessDeniedHandler.class, GlobalExceptionHandler.class,
            AuthService.class);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PlayerRepository playerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void setUp()
    {
        operatorRepository.deleteAllInBatch();
        playerRepository.deleteAllInBatch();
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
        playerRepository.save(PlayerEntity.from(
                new Player(7, "SilentFox", PlayerStatus.ACTIVE, 500, CREATED, CREATED)));

        appender.start();
        LOGGING_CLASSES.forEach(type -> ((Logger) LoggerFactory.getLogger(type)).addAppender(appender));
    }

    @AfterEach
    void tearDown()
    {
        LOGGING_CLASSES.forEach(type -> ((Logger) LoggerFactory.getLogger(type)).detachAppender(appender));
        appender.stop();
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

    private int send(MockHttpServletRequestBuilder request, String token) throws Exception
    {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    /** 이 클래스가 로그를 시작한 뒤 남은 로그만 본다. (로그인 요청은 위 세 클래스에 로그를 남기지 않는다.) */
    private List<ILoggingEvent> events()
    {
        return List.copyOf(appender.list);
    }

    private static String messageOf(ILoggingEvent event)
    {
        return event.getFormattedMessage();
    }

    @Test
    @DisplayName("토큰 없는 401은 info로 메서드와 경로를 남기고 쿼리 문자열은 남기지 않는다")
    void unauthenticatedIsLogged() throws Exception
    {
        mockMvc.perform(get("/api/me").queryParam("access_token", "SECRET-QUERY-TOKEN"));

        assertThat(events()).singleElement().satisfies(event ->
        {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getLoggerName()).isEqualTo(ProblemAuthenticationEntryPoint.class.getName());
            assertThat(messageOf(event)).contains("GET /api/me").doesNotContain("SECRET-QUERY-TOKEN");
        });
    }

    @Test
    @DisplayName("틀린 토큰으로 온 401에도 토큰 값은 로그에 남지 않는다")
    void invalidTokenValueIsNotLogged() throws Exception
    {
        assertThat(send(get("/api/me"), "SECRET-TOKEN-VALUE")).isEqualTo(401);

        assertThat(events()).hasSize(1);
        assertThat(events()).allSatisfy(event ->
                assertThat(messageOf(event)).doesNotContain("SECRET-TOKEN-VALUE").doesNotContain("Bearer"));
    }

    @Test
    @DisplayName("그룹 권한이 없는 403은 warn으로 운영자 ID, 요청, 필요한 그룹을 남긴다")
    void forbiddenIsLogged() throws Exception
    {
        String token = login("viewer01");

        assertThat(send(put("/api/players/7").contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"a\"}"),
                token)).isEqualTo(403);

        assertThat(events()).singleElement().satisfies(event ->
        {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getLoggerName()).isEqualTo(ProblemAccessDeniedHandler.class.getName());
            assertThat(messageOf(event))
                    .contains("operatorId=2", "PUT /api/players/7", "requiredGroup=PLAYER_UPDATE")
                    .doesNotContain(token);
        });
    }

    @Test
    @DisplayName("규칙에 없는 API로 막힌 403은 필요한 그룹이 없다고 남긴다")
    void defaultDenyIsLogged() throws Exception
    {
        String token = login("supervisor01");

        assertThat(send(delete("/api/players/7"), token)).isEqualTo(403);

        assertThat(events()).singleElement().satisfies(event ->
                assertThat(messageOf(event)).contains("operatorId=4", "DELETE /api/players/7", "requiredGroup=none"));
    }

    @Test
    @DisplayName("정의되지 않은 필드로 거부된 400은 상태와 예외 종류만 남기고 본문 내용은 남기지 않는다")
    void springMvcRejectionIsLogged() throws Exception
    {
        String token = login("operator01");

        assertThat(send(put("/api/players/7").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"a\",\"gems\":999999}"), token)).isEqualTo(400);

        assertThat(events()).singleElement().satisfies(event ->
        {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getLoggerName()).isEqualTo(GlobalExceptionHandler.class.getName());
            assertThat(messageOf(event))
                    .contains("status=400", "HttpMessageNotReadableException", "PUT /api/players/7")
                    .doesNotContain("gems")
                    .doesNotContain("999999");
        });
    }

    @Test
    @DisplayName("없는 경로 404와 허용하지 않는 메서드 405도 로그에 남는다")
    void notFoundAndMethodNotAllowedAreLogged() throws Exception
    {
        String token = login("viewer01");

        assertThat(send(get("/other/missing"), token)).isEqualTo(404);
        assertThat(mockMvc.perform(get("/api/auth/login")).andReturn().getResponse().getStatus()).isEqualTo(405);

        assertThat(events()).extracting(RejectedRequestLoggingTest::messageOf).anySatisfy(message ->
                assertThat(message).contains("status=404", "GET /other/missing"));
        assertThat(events()).extracting(RejectedRequestLoggingTest::messageOf).anySatisfy(message ->
                assertThat(message).contains("status=405", "HttpRequestMethodNotSupportedException", "GET /api/auth/login"));
    }

    @Test
    @DisplayName("도메인 규칙 위반 400은 한 번만 남는다")
    void domainRejectionIsLoggedOnce() throws Exception
    {
        String token = login("operator01");

        assertThat(send(put("/api/players/7").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"has space\"}"), token)).isEqualTo(400);

        assertThat(events()).singleElement().satisfies(event ->
                assertThat(messageOf(event)).contains("Domain rule violated", "INVALID_INPUT"));
    }

    @Test
    @DisplayName("정상 요청은 거부 로그를 남기지 않는다")
    void successfulRequestsAreNotLogged() throws Exception
    {
        String token = login("operator01");

        assertThat(send(get("/api/me"), token)).isEqualTo(200);
        assertThat(send(get("/api/players"), token)).isEqualTo(200);

        assertThat(events()).isEmpty();
    }

    /** 요청을 보낸 곳의 주소를 지정한다. 테스트 요청의 기본 주소는 127.0.0.1이다. */
    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String address)
    {
        return request.with(servletRequest ->
        {
            servletRequest.setRemoteAddr(address);
            return servletRequest;
        });
    }

    @Test
    @DisplayName("401과 403 로그에는 요청을 보낸 클라이언트 주소가 남는다")
    void clientAddressIsLogged() throws Exception
    {
        String token = login("viewer01");

        mockMvc.perform(from(get("/api/me"), "203.0.113.5"));
        mockMvc.perform(from(put("/api/players/7"), "198.51.100.9")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"a\"}"));

        assertThat(events()).extracting(RejectedRequestLoggingTest::messageOf).satisfiesExactly(
                first -> assertThat(first).contains("GET /api/me", "clientAddress=203.0.113.5"),
                second -> assertThat(second).contains("PUT /api/players/7", "clientAddress=198.51.100.9"));
    }

    @Test
    @DisplayName("X-Forwarded-For 같은 프록시 헤더로 보낸 주소는 무시하고 실제 연결 주소를 남긴다")
    void forwardedHeadersAreIgnored() throws Exception
    {
        mockMvc.perform(from(get("/api/me"), "203.0.113.5")
                .header("X-Forwarded-For", "10.0.0.99")
                .header("Forwarded", "for=10.0.0.98")
                .header("X-Real-IP", "10.0.0.97"));

        assertThat(events()).singleElement().satisfies(event ->
                assertThat(messageOf(event))
                        .contains("clientAddress=203.0.113.5")
                        .doesNotContain("10.0.0."));
    }

    @Test
    @DisplayName("로그인 실패 로그에도 클라이언트 주소가 남고 입력한 로그인 ID와 암호는 남지 않는다")
    void failedLoginLogsAddress() throws Exception
    {
        mockMvc.perform(from(post("/api/auth/login"), "203.0.113.5")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"viewer01\",\"password\":\"wrong-password\"}"));
        mockMvc.perform(from(post("/api/auth/login"), "203.0.113.6")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"nobody-here\",\"password\":\"" + PASSWORD + "\"}"));

        List<ILoggingEvent> failures = events().stream()
                .filter(event -> event.getLoggerName().equals(AuthService.class.getName()))
                .toList();
        assertThat(failures).extracting(RejectedRequestLoggingTest::messageOf).satisfiesExactly(
                first -> assertThat(first).contains("Login failed", "clientAddress=203.0.113.5"),
                second -> assertThat(second).contains("Login failed", "clientAddress=203.0.113.6"));
        assertThat(failures).allSatisfy(event -> assertThat(messageOf(event))
                .doesNotContain("viewer01", "nobody-here", "wrong-password", PASSWORD));
    }

    @Test
    @DisplayName("비활성(DISABLED) 운영자의 로그인 실패 로그에도 주소가 남는다")
    void disabledLoginLogsAddress() throws Exception
    {
        save(1, "disabled01", OperatorLevel.DISABLED);

        mockMvc.perform(from(post("/api/auth/login"), "203.0.113.7")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"disabled01\",\"password\":\"" + PASSWORD + "\"}"));

        assertThat(events()).extracting(RejectedRequestLoggingTest::messageOf).anySatisfy(message ->
                assertThat(message).contains("disabled operator id=1", "clientAddress=203.0.113.7"));
    }
}
