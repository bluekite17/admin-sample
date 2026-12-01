package com.example.admin.security;

import com.example.admin.domain.model.Operator;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Spring Security가 로그인한 사람을 표현하는 {@link UserDetails}를 운영자 모델로 감싼 것.
 *
 * <p>일부러 "활성" 여부(isEnabled)를 항상 true로 둔다. Spring Security는 비활성 계정을 암호 확인 전에
 * 거부하는데, 그러면 암호를 계산하지 않아 응답이 빨라지고 그 시간 차이로 비활성 계정을 알아낼 수 있다.
 * DISABLED 거부는 암호를 확인한 뒤 AuthService에서 한다.
 *
 * <p>권한(authorities)도 비워 둔다. 이 앱의 권한은 Spring의 역할 문자열이 아니라
 * 도메인의 PermissionPolicy가 레벨로 판단한다.
 */
public record OperatorPrincipal(Operator operator) implements UserDetails
{
    public long operatorId()
    {
        return operator.id();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities()
    {
        return List.of();
    }

    @Override
    public String getPassword()
    {
        return operator.passwordHash();
    }

    @Override
    public String getUsername()
    {
        return operator.loginId();
    }
}
