package com.example.admin.security;

import com.example.admin.domain.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 로그인은 했지만 그 API 그룹을 쓸 수 없는 운영자에게 403을 돌려준다.
 *
 * <p>응답에는 필요했던 그룹 이름({@code requiredGroup})만 알린다. 어떤 레벨이 그 그룹을 쓸 수 있는지,
 * 다른 그룹이 무엇이 있는지 같은 정책 내부 구조는 알리지 않는다.
 * 그룹 정보가 없는 거부(어느 그룹에도 매핑되지 않은 API)는 {@code requiredGroup} 없이 응답한다.
 *
 * <p>누가 어떤 API를 시도했다가 막혔는지는 서버 로그에 남긴다(운영자 ID, 메서드, 경로, 필요한 그룹).
 * 응답에는 정책을 숨기지만 운영하는 쪽은 알아야 하기 때문이다. 클라이언트 주소는 실제 연결 주소(getRemoteAddr)만 남기고
 * 프록시 헤더는 읽지 않는다. 토큰과 쿼리 문자열은 남기지 않는다.
 */
public class ProblemAccessDeniedHandler implements AccessDeniedHandler
{
    private static final Logger log = LoggerFactory.getLogger(ProblemAccessDeniedHandler.class);

    private static final String DETAIL = "Access denied";

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException
    {
        String group = null;
        if (accessDeniedException instanceof AuthorizationDeniedException denied
                && denied.getAuthorizationResult() instanceof ApiGroupAuthorizationManager.GroupAuthorizationResult result)
        {
            group = result.requiredGroup().name();
        }
        log.warn("Access denied: operatorId={}, request={} {}, requiredGroup={}, clientAddress={}",
                operatorIdOf(SecurityContextHolder.getContext().getAuthentication()),
                request.getMethod(), request.getRequestURI(), group == null ? "none" : group, request.getRemoteAddr());
        ProblemResponses.write(
                response, HttpStatus.FORBIDDEN, DETAIL, ErrorCode.ACCESS_DENIED.name(),
                group == null ? null : "requiredGroup", group);
    }

    private static String operatorIdOf(Authentication authentication)
    {
        return authentication != null && authentication.getPrincipal() instanceof OperatorPrincipal principal
                ? String.valueOf(principal.operatorId())
                : "unknown";
    }
}
