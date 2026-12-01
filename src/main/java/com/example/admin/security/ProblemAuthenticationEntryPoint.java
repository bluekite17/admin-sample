package com.example.admin.security;

import com.example.admin.domain.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 인증이 필요한 요청에 인증 정보가 없거나 틀렸을 때 401을 돌려준다.
 *
 * <p>Spring Security 필터는 컨트롤러보다 앞에서 동작하므로 {@code GlobalExceptionHandler}가 이 오류를 받지 못한다.
 * 그래서 다른 오류 응답과 같은 모양(application/problem+json, code 필드)을 여기서 직접 쓴다.
 * 토큰이 없는 경우, 틀린 경우, 만료된 경우를 구별하지 않고 같은 응답을 준다.
 */
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint
{
    private static final String DETAIL = "Authentication required";

    // 고정 문장뿐이라 JSON 라이브러리 없이 문자열로 쓴다. 요청에서 온 값은 넣지 않는다.
    private static final String BODY = "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,"
            + "\"detail\":\"" + DETAIL + "\",\"code\":\"" + ErrorCode.AUTHENTICATION_FAILED.name() + "\"}";

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException
    {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        // 401 응답은 어떤 인증 방식을 쓰는지 알려야 한다(RFC 9110).
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(BODY);
    }
}
