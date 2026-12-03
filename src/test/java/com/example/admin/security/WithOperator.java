package com.example.admin.security;

import com.example.admin.domain.model.OperatorLevel;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.test.context.support.WithSecurityContext;

/**
 * 테스트 요청을 지정한 레벨의 운영자가 로그인한 것처럼 만든다. 로그인과 토큰 확인을 거치지 않고
 * 곧바로 인증된 상태로 시작하므로, 인증이 아닌 다른 동작을 확인하는 테스트에서 쓴다.
 *
 * <p>{@code @WithMockUser}는 Spring의 기본 사용자를 만들기 때문에 이 앱의 {@link OperatorPrincipal}이 아니어서
 * API 그룹 검사를 통과하지 못한다.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@WithSecurityContext(factory = WithOperatorSecurityContextFactory.class)
public @interface WithOperator
{
    OperatorLevel level() default OperatorLevel.VIEWER;

    /** 이력에 기록되는 운영자 ID를 확인할 때 플레이어 ID와 구별되도록 바꿀 수 있다. */
    long operatorId() default 1;
}
