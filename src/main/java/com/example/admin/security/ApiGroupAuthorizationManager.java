package com.example.admin.security;

import com.example.admin.domain.permission.ApiGroup;
import com.example.admin.domain.permission.PermissionPolicy;
import java.util.function.Supplier;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * 요청한 운영자의 레벨이 필요한 API 그룹을 쓸 수 있는지 확인한다. 판단은 {@link PermissionPolicy}가 한다.
 *
 * <p>Spring의 역할(hasRole)과 권한 문자열(hasAuthority)을 쓰지 않고 정책 클래스를 직접 부르는 이유는,
 * 레벨별 권한이 정책 한 곳(PermissionPolicy)에만 있도록 하려는 것이다. 역할 문자열로 옮기면 같은 규칙이
 * 두 곳에 생겨 어긋날 수 있다.
 *
 * <p>인증되지 않은 요청도 거부(false)로 답한다. 이 경우 Spring Security가 익명 사용자로 보고 401로 처리하므로
 * 403이 되지 않는다.
 */
public class ApiGroupAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext>
{
    private final PermissionPolicy policy;
    private final ApiGroup requiredGroup;

    public ApiGroupAuthorizationManager(PermissionPolicy policy, ApiGroup requiredGroup)
    {
        this.policy = policy;
        this.requiredGroup = requiredGroup;
    }

    @Override
    public AuthorizationResult authorize(
            Supplier<? extends Authentication> authentication, RequestAuthorizationContext context)
    {
        Authentication current = authentication.get();
        boolean allowed = current != null
                && current.isAuthenticated()
                && current.getPrincipal() instanceof OperatorPrincipal principal
                && policy.allows(principal.operator(), requiredGroup);
        return new GroupAuthorizationResult(allowed, requiredGroup);
    }

    /** 결과에 필요한 그룹을 함께 실어, 403 응답에서 어떤 그룹이 필요했는지 알릴 수 있게 한다. */
    public record GroupAuthorizationResult(boolean granted, ApiGroup requiredGroup) implements AuthorizationResult
    {
        @Override
        public boolean isGranted()
        {
            return granted;
        }
    }
}
