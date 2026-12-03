package com.example.admin.security;

import com.example.admin.domain.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 인증이 필요한 요청에 인증 정보가 없거나 틀렸을 때 401을 돌려준다.
 * 토큰이 없는 경우, 틀린 경우, 만료된 경우를 구별하지 않고 같은 응답을 준다.
 *
 * <p>거부된 요청은 메서드와 경로만 로그에 남긴다. Authorization 헤더와 토큰 값, 쿼리 문자열(토큰이나 개인 정보가
 * 실려 올 수 있다)은 남기지 않는다. 클라이언트 주소는 소켓의 실제 연결 주소(getRemoteAddr)만 남기고 X-Forwarded-For
 * 같은 헤더는 읽지 않는다(클라이언트가 조작할 수 있다). 로그인 전의 요청도 모두 여기로 오기 때문에 양이 많을 수 있어 info로 남긴다.
 */
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint
{
    private static final Logger log = LoggerFactory.getLogger(ProblemAuthenticationEntryPoint.class);

    private static final String DETAIL = "Authentication required";

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException
    {
        log.info("Unauthenticated request rejected: {} {}, clientAddress={}",
                request.getMethod(), request.getRequestURI(), request.getRemoteAddr());
        // 401 응답은 어떤 인증 방식을 쓰는지 알려야 한다(RFC 9110).
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        ProblemResponses.write(
                response, HttpStatus.UNAUTHORIZED, DETAIL, ErrorCode.AUTHENTICATION_FAILED.name(), null, null);
    }
}
