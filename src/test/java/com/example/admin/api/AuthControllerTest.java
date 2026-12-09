package com.example.admin.api;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.security.IssuedToken;
import com.example.admin.persistence.OperatorRepository;
import com.example.admin.security.SecurityConfig;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.security.TokenStore;
import com.example.admin.security.WithOperator;
import com.example.admin.service.AuthService;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest
{
    @Autowired
    private MockMvc mockMvc;

    // 서비스는 가짜로 바꿔 끼워, 여기서는 HTTP 요청과 응답 모양만 확인한다.
    @MockitoBean
    private AuthService authService;

    // SecurityConfig가 토큰 필터를 만들 때 필요한 빈들. 로그인 경로는 토큰 없이 열려 있어 쓰이지 않는다.
    @MockitoBean
    private TokenStore tokenStore;

    @MockitoBean
    private OperatorRepository operatorRepository;

    @Test
    @DisplayName("로그인에 성공하면 토큰과 만료 시각을 200으로 응답한다")
    void loginResponse() throws Exception
    {
        given(authService.login("viewer01", "pw", "127.0.0.1"))
                .willReturn(new IssuedToken("token-value", Instant.parse("2026-12-01T00:30:00Z")));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"viewer01\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("token-value"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-01T00:30:00Z"));

        verify(authService).login("viewer01", "pw", "127.0.0.1");
    }

    @Test
    @DisplayName("서비스가 인증 실패를 던지면 401로 응답한다")
    void authenticationFailed() throws Exception
    {
        given(authService.login("viewer01", "bad", "127.0.0.1"))
                .willThrow(new DomainException(ErrorCode.AUTHENTICATION_FAILED, "Invalid login id or password"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loginId\":\"viewer01\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));
    }

    @Test
    @DisplayName("본문이 없으면 400으로 응답한다")
    void missingBody() throws Exception
    {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("요청과 응답 객체를 문자열로 찍어도 암호와 토큰은 나오지 않는다")
    void secretsAreNotPrinted()
    {
        String request = new LoginRequest("viewer01", "my-secret-password").toString();
        String response = LoginResponse.from(new IssuedToken("my-secret-token", Instant.EPOCH)).toString();

        org.assertj.core.api.Assertions.assertThat(request).contains("viewer01").doesNotContain("my-secret-password");
        org.assertj.core.api.Assertions.assertThat(response).doesNotContain("my-secret-token");
    }

    @Test
    @WithOperator(level = OperatorLevel.VIEWER, operatorId = 2)
    @DisplayName("로그아웃은 요청에 쓴 토큰을 서비스에 넘기고 204로 응답한다")
    void logoutPassesRequestToken() throws Exception
    {
        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer token-value"))
                .andExpect(status().isNoContent());

        verify(authService).logout(2L, "token-value");
    }

    @Test
    @DisplayName("로그인하지 않고 로그아웃하면 401이고 서비스를 부르지 않는다")
    void logoutRequiresLogin() throws Exception
    {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_FAILED"));

        verifyNoInteractions(authService);
    }
}
