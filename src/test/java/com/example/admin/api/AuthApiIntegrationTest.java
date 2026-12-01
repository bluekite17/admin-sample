package com.example.admin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.TokenStore;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 로그인 API를 실제 연결(컨트롤러, 서비스, Spring Security, SQLite, 토큰 저장소)로 확인한다.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:target/auth-api-test.db",
        "spring.jpa.hibernate.ddl-auto=create"
})
@AutoConfigureMockMvc
class AuthApiIntegrationTest
{
    private static final String PASSWORD = "test-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OperatorRepository operatorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TokenStore tokenStore;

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

    private static String body(String loginId, String password)
    {
        return "{\"loginId\":\"" + loginId + "\",\"password\":\"" + password + "\"}";
    }

    private MvcResult login(String loginId, String password) throws Exception
    {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(loginId, password)))
                .andReturn();
    }

    @Test
    @DisplayName("올바른 로그인 ID와 암호로 토큰을 받는다")
    void loginSucceeds() throws Exception
    {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("viewer01", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresAt").isString());
    }

    @Test
    @DisplayName("활성 레벨(VIEWER, OPERATOR, SUPERVISOR)은 모두 로그인할 수 있다")
    void activeLevelsCanLogIn() throws Exception
    {
        for (String loginId : List.of("viewer01", "operator01", "supervisor01"))
        {
            assertThat(login(loginId, PASSWORD).getResponse().getStatus()).as(loginId).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("받은 토큰은 그 운영자의 토큰으로 확인된다")
    void issuedTokenBelongsToOperator() throws Exception
    {
        String response = login("operator01", PASSWORD).getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(response, "$.accessToken");

        assertThat(tokenStore.authenticate(token)).contains(3L);
    }

    @Test
    @DisplayName("로그인할 때마다 다른 토큰을 받는다")
    void tokensDiffer() throws Exception
    {
        String first = com.jayway.jsonpath.JsonPath.read(
                login("viewer01", PASSWORD).getResponse().getContentAsString(), "$.accessToken");
        String second = com.jayway.jsonpath.JsonPath.read(
                login("viewer01", PASSWORD).getResponse().getContentAsString(), "$.accessToken");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("틀린 암호는 401과 AUTHENTICATION_FAILED로 응답한다")
    void wrongPassword() throws Exception
    {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("viewer01", "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("Invalid login id or password"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("비활성(DISABLED) 운영자는 암호가 맞아도 로그인할 수 없다")
    void disabledOperatorIsRejected() throws Exception
    {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("disabled01", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"))
                .andExpect(content().string(not(containsString("accessToken"))));
    }

    @Test
    @DisplayName("없는 계정, 틀린 암호, 비활성 계정은 응답 본문이 모두 같아 구별할 수 없다")
    void failureResponsesAreIdentical() throws Exception
    {
        String unknown = login("nobody", PASSWORD).getResponse().getContentAsString();
        String wrongPassword = login("viewer01", "wrong-password").getResponse().getContentAsString();
        String disabled = login("disabled01", PASSWORD).getResponse().getContentAsString();

        assertThat(unknown).isEqualTo(wrongPassword).isEqualTo(disabled);
    }

    @Test
    @DisplayName("로그인 ID는 대소문자를 구분한다")
    void loginIdIsCaseSensitive() throws Exception
    {
        assertThat(login("VIEWER01", PASSWORD).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("로그인 ID나 암호가 비어 있으면 400으로 응답한다")
    void blankInput() throws Exception
    {
        for (String json : List.of(
                body("", PASSWORD), body("viewer01", ""), body("   ", PASSWORD), "{}", "{\"loginId\":\"viewer01\"}"))
        {
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("너무 긴 로그인 ID나 암호는 400으로 응답한다")
    void tooLongInput() throws Exception
    {
        assertThat(login("a".repeat(51), PASSWORD).getResponse().getStatus()).isEqualTo(400);
        assertThat(login("viewer01", "a".repeat(73)).getResponse().getStatus()).isEqualTo(400);
        // 한글은 글자당 3바이트라 24글자면 72바이트를 넘는다.
        assertThat(login("viewer01", "가".repeat(25)).getResponse().getStatus()).isEqualTo(400);
        // 경계: 72바이트까지는 입력으로 받아서 인증을 시도한다(암호가 달라 401).
        assertThat(login("viewer01", "a".repeat(72)).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("깨진 JSON은 400으로 응답한다")
    void malformedJson() throws Exception
    {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("로그인 경로에 GET을 보내면 405로 응답한다")
    void getIsNotAllowed() throws Exception
    {
        mockMvc.perform(get("/api/auth/login"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("응답 어디에도 암호나 암호 해시는 나오지 않는다")
    void noSecretsInResponse() throws Exception
    {
        String success = login("viewer01", PASSWORD).getResponse().getContentAsString();
        String failure = login("viewer01", "wrong-password").getResponse().getContentAsString();
        String hash = operatorRepository.findByLoginId("viewer01").orElseThrow().toDomain().passwordHash();

        assertThat(success).doesNotContain(PASSWORD).doesNotContain(hash);
        assertThat(failure).doesNotContain("wrong-password").doesNotContain(hash);
    }
}
