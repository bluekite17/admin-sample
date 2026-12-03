package com.example.admin.security;

import com.example.admin.domain.model.Operator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

class WithOperatorSecurityContextFactory implements WithSecurityContextFactory<WithOperator>
{
    @Override
    public SecurityContext createSecurityContext(WithOperator annotation)
    {
        Operator operator = new Operator(annotation.operatorId(), "test-operator", "test-hash", annotation.level());
        OperatorPrincipal principal = new OperatorPrincipal(operator);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        return context;
    }
}
