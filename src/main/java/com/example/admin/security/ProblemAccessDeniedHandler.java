package com.example.admin.security;

import com.example.admin.domain.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 로그인은 했지만 그 API 그룹을 쓸 수 없는 운영자에게 403을 돌려준다.
 *
 * <p>응답에는 필요했던 그룹 이름({@code requiredGroup})만 알린다. 어떤 레벨이 그 그룹을 쓸 수 있는지,
 * 다른 그룹이 무엇이 있는지 같은 정책 내부 구조는 알리지 않는다.
 * 그룹 정보가 없는 거부(어느 그룹에도 매핑되지 않은 API)는 {@code requiredGroup} 없이 응답한다.
 */
public class ProblemAccessDeniedHandler implements AccessDeniedHandler
{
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
        ProblemResponses.write(
                response, HttpStatus.FORBIDDEN, DETAIL, ErrorCode.ACCESS_DENIED.name(),
                group == null ? null : "requiredGroup", group);
    }
}
