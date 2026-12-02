package com.example.admin.security;

import com.example.admin.domain.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 인증이 필요한 요청에 인증 정보가 없거나 틀렸을 때 401을 돌려준다.
 * 토큰이 없는 경우, 틀린 경우, 만료된 경우를 구별하지 않고 같은 응답을 준다.
 */
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint
{
    private static final String DETAIL = "Authentication required";

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException
    {
        // 401 응답은 어떤 인증 방식을 쓰는지 알려야 한다(RFC 9110).
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        ProblemResponses.write(
                response, HttpStatus.UNAUTHORIZED, DETAIL, ErrorCode.AUTHENTICATION_FAILED.name(), null, null);
    }
}
