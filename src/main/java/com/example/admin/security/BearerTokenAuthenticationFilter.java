package com.example.admin.security;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.persistence.OperatorEntity;
import com.example.admin.persistence.OperatorRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청의 {@code Authorization: Bearer <토큰>} 헤더를 읽어 로그인한 운영자를 확인하는 필터.
 *
 * <p>이 필터는 요청을 거부하지 않는다. 토큰이 유효하면 SecurityContext에 운영자를 넣고, 아니면 비워 둔 채 다음으로
 * 넘긴다. 인증이 필요한 경로인데 비어 있으면 뒤의 권한 검사 단계가 401로 막는다(역할 분리).
 *
 * <p>요청마다 운영자를 DB에서 다시 읽는다. 토큰에는 레벨을 담지 않으므로, 로그인한 뒤에 레벨이 바뀌거나
 * DISABLED가 되어도 다음 요청부터 바로 반영된다. 운영자가 없어졌거나 DISABLED면 토큰이 유효해도 인증하지 않는다.
 *
 * <p>일부러 {@code @Component}로 만들지 않는다. 필터가 빈이면 Spring Boot가 보안 필터 체인과 별개로 한 번 더
 * 등록해 요청마다 두 번 실행된다. {@link SecurityConfig}가 직접 만들어 보안 체인에만 끼워 넣는다.
 */
public class BearerTokenAuthenticationFilter extends OncePerRequestFilter
{
    private static final String SCHEME = "Bearer";

    private final TokenStore tokenStore;
    private final OperatorRepository operatorRepository;

    public BearerTokenAuthenticationFilter(TokenStore tokenStore, OperatorRepository operatorRepository)
    {
        this.tokenStore = tokenStore;
        this.operatorRepository = operatorRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException
    {
        extractToken(request)
                .flatMap(tokenStore::authenticate)
                .flatMap(this::findActiveOperator)
                .ifPresent(operator -> setAuthentication(new OperatorPrincipal(operator)));
        chain.doFilter(request, response);
    }

    /**
     * "Bearer 토큰" 형태가 아니면 비어 있다. 방식 이름은 대소문자를 구분하지 않는다(RFC 9110).
     * 로그아웃처럼 지금 요청의 토큰이 필요한 곳도 같은 규칙으로 읽도록 공개한다.
     */
    public static Optional<String> extractToken(HttpServletRequest request)
    {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.length() <= SCHEME.length() + 1
                || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())
                || header.charAt(SCHEME.length()) != ' ')
        {
            return Optional.empty();
        }
        String token = header.substring(SCHEME.length() + 1).trim();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }

    private Optional<Operator> findActiveOperator(long operatorId)
    {
        return operatorRepository.findById(operatorId)
                .map(OperatorEntity::toDomain)
                .filter(operator -> operator.level() != OperatorLevel.DISABLED);
    }

    private static void setAuthentication(OperatorPrincipal principal)
    {
        // 공유 컨텍스트를 고치지 않고 새로 만들어 넣는다.
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }
}
