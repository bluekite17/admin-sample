package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.AuditLogRepository;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 요청 ID(X-Request-Id)가 성공과 오류 응답, 보안 단계에서 끝나는 응답(401, 403), 로그에 모두 같은 값으로 붙는지 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/request-id-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class RequestIdIntegrationTest
{
    private static final String HEADER = "X-Request-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Logger handlerLogger;

    @BeforeEach
    void setUp()
    {
        auditLogRepository.deleteAllInBatch();
        operatorRepository.deleteAllInBatch();
        operatorRepository.save(OperatorEntity.from(
                new Operator(2, "viewer01", passwordEncoder.encode(PASSWORD), OperatorLevel.VIEWER)));
        handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        logs.start();
        handlerLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown()
    {
        handlerLogger.detachAppender(logs);
    }

    private String login() throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"viewer01\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception
    {
        return mockMvc.perform(request).andReturn().getResponse();
    }

    private static String bodyRequestId(MockHttpServletResponse response) throws Exception
    {
        return JsonPath.read(response.getContentAsString(), "$.requestId");
    }

    @Test
    @DisplayName("성공 응답에도 서버가 만든 UUID 요청 ID가 헤더에 붙고, 요청마다 다르다")
    void successResponseHasHeader() throws Exception
    {
        MockHttpServletResponse first = call(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login()));
        MockHttpServletResponse second = call(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login()));

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(UUID.fromString(first.getHeader(HEADER))).isNotNull();
        assertThat(first.getHeader(HEADER)).isNotEqualTo(second.getHeader(HEADER));
    }

    @Test
    @DisplayName("클라이언트가 보낸 X-Request-Id는 받지 않고 서버가 새로 만든다")
    void clientSuppliedIdIsIgnored() throws Exception
    {
        MockHttpServletResponse response = call(get("/api/me")
                .header(HEADER, "forged-id\nINFO fake log line")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login()));

        assertThat(response.getHeader(HEADER)).isNotEqualTo("forged-id\nINFO fake log line");
        assertThat(UUID.fromString(response.getHeader(HEADER))).isNotNull();
    }

    @Test
    @DisplayName("로그인하지 않은 401 응답에도 헤더와 같은 요청 ID가 본문에 있다")
    void unauthorizedResponseHasRequestId() throws Exception
    {
        MockHttpServletResponse response = call(get("/api/me"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HEADER)).isNotNull();
        assertThat(bodyRequestId(response)).isEqualTo(response.getHeader(HEADER));
    }

    @Test
    @DisplayName("권한이 없는 403 응답에도 헤더와 같은 요청 ID가 본문에 있다")
    void forbiddenResponseHasRequestId() throws Exception
    {
        MockHttpServletResponse response = call(post("/api/approvals")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login())
                .contentType(MediaType.APPLICATION_JSON).content("{}"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(bodyRequestId(response)).isEqualTo(response.getHeader(HEADER));
    }

    @Test
    @DisplayName("입력 오류(400)와 없는 경로(404) 응답 본문에도 헤더와 같은 요청 ID가 있다")
    void handledErrorsHaveRequestId() throws Exception
    {
        String token = login();
        MockHttpServletResponse badRequest = call(
                get("/api/players?size=101").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
        MockHttpServletResponse missing = call(
                get("/api/players/9999").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
        // 그룹에 연결되지 않은 경로는 접근 제어가 막지만, 연결된 경로의 없는 하위 경로는 Spring MVC의 404다.
        MockHttpServletResponse noHandler = call(
                get("/api/players/1/unknown").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));

        assertThat(badRequest.getStatus()).isEqualTo(400);
        assertThat(bodyRequestId(badRequest)).isEqualTo(badRequest.getHeader(HEADER));
        assertThat(missing.getStatus()).isEqualTo(404);
        assertThat(bodyRequestId(missing)).isEqualTo(missing.getHeader(HEADER));
        assertThat(noHandler.getHeader(HEADER)).isNotNull();
    }

    @Test
    @DisplayName("요청을 처리하는 동안 찍힌 로그에 같은 요청 ID가 붙고, 요청이 끝나면 지워진다")
    void logsCarryRequestIdAndAreCleared() throws Exception
    {
        MockHttpServletResponse response = call(
                get("/api/players/9999").header(HttpHeaders.AUTHORIZATION, "Bearer " + login()));

        assertThat(logs.list).isNotEmpty();
        assertThat(logs.list).allSatisfy(event ->
                assertThat(event.getMDCPropertyMap()).containsEntry("requestId", response.getHeader(HEADER)));
        // MockMvc는 이 테스트 스레드에서 요청을 처리하므로, 지우지 않았다면 여기에 남아 있다.
        assertThat(MDC.get("requestId")).isNull();
    }
}
