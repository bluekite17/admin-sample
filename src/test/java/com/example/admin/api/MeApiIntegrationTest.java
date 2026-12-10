package com.example.admin.api;

import static com.example.admin.TestCredentials.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 토큰 인증과 {@code GET /api/me}를 실제 연결(로그인으로 받은 토큰, 인증 필터, SQLite)로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/me-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class MeApiIntegrationTest
{

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void saveOperators()
    {
        operatorRepository.deleteAllInBatch();
        save(1, "disabled01", OperatorLevel.DISABLED);
        save(2, "viewer01", OperatorLevel.VIEWER);
        save(3, "operator01", OperatorLevel.OPERATOR);
        save(4, "supervisor01", OperatorLevel.SUPERVISOR);
    }

    private void save(long id, String loginId, OperatorLevel level)
    {
        operatorRepository.save(OperatorEntity.from(
                new Operator(id, loginId, passwordEncoder.encode(PASSWORD), level)));
    }

    private String loginAndGetToken(String loginId) throws Exception
    {
        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private static String bearer(String token)
    {
        return "Bearer " + token;
    }

    @Test
    @DisplayName("VIEWER는 본인 레벨과 조회 그룹만 받는다")
    void viewerMe() throws Exception
    {
        String token = loginAndGetToken("viewer01");

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.loginId").value("viewer01"))
                .andExpect(jsonPath("$.level").value("VIEWER"))
                .andExpect(jsonPath("$.apiGroups", contains("PLAYER_READ", "AUDIT_LOG_READ")));
    }

    @Test
    @DisplayName("OPERATOR와 SUPERVISOR는 레벨에 맞는 그룹을 받는다")
    void higherLevelsMe() throws Exception
    {
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(loginAndGetToken("operator01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("OPERATOR"))
                .andExpect(jsonPath("$.apiGroups", contains(
                        "PLAYER_READ", "PLAYER_UPDATE", "AUDIT_LOG_READ", "APPROVAL_REQUEST", "APPROVAL_READ")));

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(loginAndGetToken("supervisor01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("SUPERVISOR"))
                .andExpect(jsonPath("$.apiGroups", hasSize(6)));
    }

    @Test
    @DisplayName("응답에는 본인의 로그인 ID, 레벨, 그룹만 있고 암호 해시나 다른 운영자 정보는 없다")
    void meOnlyContainsOwnInfo() throws Exception
    {
        String token = loginAndGetToken("viewer01");
        String hash = operatorRepository.findByLoginId("viewer01").orElseThrow().toDomain().passwordHash();

        String body = mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(jsonPath("$.*", hasSize(3)))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(hash).doesNotContain("operator01").doesNotContain("supervisor01");
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401과 AUTHENTICATION_FAILED로 응답한다")
    void noToken() throws Exception
    {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("Authentication required"));
    }

    @Test
    @DisplayName("모르는 토큰, 다른 인증 방식, 빈 토큰은 모두 같은 401로 응답한다")
    void invalidCredentialsAreIdentical() throws Exception
    {
        // 요청 ID는 요청마다 달라야 하는 값이라 비교에서 뺀다. 나머지 본문이 같아야 한다.
        String noToken = mockMvc.perform(get("/api/me")).andReturn().getResponse().getContentAsString()
                .replaceAll(",\"requestId\":\"[^\"]*\"", "");

        for (String header : new String[] {"Bearer not-a-real-token", "Basic dmlld2VyMDE6cHc=", "Bearer ", "Bearer", "Token abc"})
        {
            String body = mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, header))
                    .andExpect(status().isUnauthorized())
                    .andReturn().getResponse().getContentAsString()
                    .replaceAll(",\"requestId\":\"[^\"]*\"", "");
            assertThat(body).isEqualTo(noToken);
        }
    }

    @Test
    @DisplayName("Bearer 방식 이름은 대소문자를 구분하지 않는다")
    void schemeIsCaseInsensitive() throws Exception
    {
        String token = loginAndGetToken("viewer01");

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "BEARER " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인한 뒤에 DISABLED가 되면 가지고 있던 토큰으로도 접근할 수 없다")
    void disabledAfterLogin() throws Exception
    {
        String token = loginAndGetToken("operator01");
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());

        save(3, "operator01", OperatorLevel.DISABLED);

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }

    @Test
    @DisplayName("로그인한 뒤에 레벨이 바뀌면 다음 요청부터 새 레벨이 반영된다")
    void levelChangeIsReflected() throws Exception
    {
        String token = loginAndGetToken("operator01");

        save(3, "operator01", OperatorLevel.VIEWER);

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("VIEWER"))
                .andExpect(jsonPath("$.apiGroups", hasSize(2)));
    }

    @Test
    @DisplayName("로그인한 뒤에 운영자가 없어지면 토큰으로 접근할 수 없다")
    void operatorRemovedAfterLogin() throws Exception
    {
        String token = loginAndGetToken("viewer01");

        operatorRepository.deleteById(2L);

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("로그인 경로를 뺀 다른 API도 토큰이 없으면 401이고, 있으면 통과한다")
    void otherEndpointsRequireLogin() throws Exception
    {
        mockMvc.perform(get("/api/players")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/players/1")).andExpect(status().isUnauthorized());
        // 없는 경로도 먼저 로그인을 요구한다. 로그인 전에는 어떤 경로가 있는지 알 수 없다.
        mockMvc.perform(get("/api/does-not-exist")).andExpect(status().isUnauthorized());

        String token = loginAndGetToken("viewer01");
        mockMvc.perform(get("/api/players").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
        // 규칙에 없는 /api 경로는 로그인했어도 기본 거부(403)다. 자세한 내용은 ApiGroupAccessIntegrationTest.
        mockMvc.perform(get("/api/does-not-exist").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("로그인 경로는 토큰이 없어도 열려 있고, 잘못된 Authorization 헤더가 있어도 로그인할 수 있다")
    void loginStaysOpen() throws Exception
    {
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer garbage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"viewer01\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("401 응답에는 토큰이나 내부 정보가 나오지 않는다")
    void unauthorizedBodyHasNoLeaks() throws Exception
    {
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer secret-token-value"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(not(containsString("secret-token-value"))));
    }
}
