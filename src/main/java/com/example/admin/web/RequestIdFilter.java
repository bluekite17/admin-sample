package com.example.admin.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청마다 ID를 만들어 응답 헤더(X-Request-Id)와 로그(MDC), 오류 응답에 연결한다.
 *
 * <p>Spring Security 필터보다 먼저 돌도록 가장 앞에 둔다. 그래야 로그인하지 않은 요청(401)이나 권한이 없는
 * 요청(403)처럼 보안 단계에서 끝나는 응답과 그 로그에도 같은 ID가 붙는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter
{
    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        String requestId = UUID.randomUUID().toString();
        MDC.put(RequestIds.MDC_KEY, requestId);
        // 본문을 쓰기 전에 헤더를 먼저 정해 둔다. 응답이 시작된 뒤에는 헤더를 바꿀 수 없다.
        response.setHeader(RequestIds.HEADER, requestId);
        try
        {
            chain.doFilter(request, response);
        }
        finally
        {
            // 서버는 스레드를 재사용한다. 지우지 않으면 다음 요청의 로그에 이 ID가 남는다.
            MDC.remove(RequestIds.MDC_KEY);
        }
    }
}
