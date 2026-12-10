package com.example.admin.security;

import com.example.admin.domain.permission.ApiGroup;
import com.example.admin.domain.permission.PermissionPolicy;
import com.example.admin.persistence.OperatorRepository;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security 설정.
 *
 * <p>Spring Security 6부터는 WebSecurityConfigurerAdapter를 상속하는 대신 {@link SecurityFilterChain}을
 * 빈으로 등록하고, 설정은 람다 DSL로 쓴다. 7에서는 {@code and()}로 이어 붙이는 옛 방식이 없어졌다.
 *
 * <p>로그인 경로를 뺀 모든 요청은 로그인(유효한 토큰)을 요구한다. 토큰을 확인하는 필터와 401 응답을 여기서 연결하고,
 * API 그룹별 접근 제어(403)도 여기서 경로 규칙으로 정한다. 새 API를 추가하면 이 규칙도 함께 추가해야 한다.
 */
@Configuration
@EnableConfigurationProperties({TokenProperties.class, PermissionProperties.class})
public class SecurityConfig
{
    /** 현재 시각을 돌려주는 시계. 토큰 만료 테스트에서 시간을 직접 움직일 수 있도록 빈으로 둔다. */
    @Bean
    public Clock clock()
    {
        return Clock.systemUTC();
    }

    /** 레벨별 권한 정책. 설정(app.auth.permissions)의 표를 검증해서 만들므로, 표가 잘못되면 시작할 때 실패한다. */
    @Bean
    public PermissionPolicy permissionPolicy(PermissionProperties properties)
    {
        return new PermissionPolicy(properties.levels());
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, TokenStore tokenStore, OperatorRepository operatorRepository,
            PermissionPolicy permissionPolicy) throws Exception
    {
        http
                // CSRF는 브라우저가 쿠키를 자동으로 보내는 점을 노리는 공격이다.
                // 이 API는 쿠키가 아니라 Authorization 헤더의 토큰으로 인증할 것이라 CSRF 보호를 끈다.
                .csrf(AbstractHttpConfigurer::disable)
                // 서버가 HTTP 세션을 만들거나 쓰지 않는다.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 기본 로그아웃(/logout)은 세션용이라 쓰지 않는다. 토큰 폐기는 POST /api/auth/logout(AuthController)이 한다.
                .logout(AbstractHttpConfigurer::disable)
                // 인증 정보가 없거나 틀린 요청은 다른 오류 응답과 같은 모양의 401로 막는다.
                // 로그인하지 않았으면 401, 로그인했지만 그룹을 쓸 수 없으면 403이다.
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(new ProblemAuthenticationEntryPoint())
                        .accessDeniedHandler(new ProblemAccessDeniedHandler()))
                // 토큰 확인은 권한 검사보다 먼저 해야 하므로 Spring Security의 로그인 필터 자리 앞에 끼운다.
                .addFilterBefore(
                        new BearerTokenAuthenticationFilter(tokenStore, operatorRepository),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        // 로그인은 토큰이 없는 상태에서 하는 것이라 열어 둔다.
                        .requestMatchers("/api/auth/login").permitAll()
                        // 로그인한 사람이면 레벨과 상관없이 자기 정보를 볼 수 있다.
                        .requestMatchers(HttpMethod.GET, "/api/me").authenticated()
                        // 로그아웃도 로그인한 사람이면 레벨과 상관없이 자기 토큰을 폐기할 수 있다.
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout").authenticated()
                        // API 그룹별 접근 제어. 경로와 메서드마다 필요한 그룹을 정하고, 레벨이 그 그룹을 쓸 수 있는지는
                        // PermissionPolicy가 판단한다. 더 좁은 경로를 먼저 적는다(위에서부터 처음 맞는 규칙이 적용된다).
                        .requestMatchers(HttpMethod.GET, "/api/players/*/audit-logs", "/api/audit-logs")
                                .access(requires(permissionPolicy, ApiGroup.AUDIT_LOG_READ))
                        .requestMatchers(HttpMethod.GET, "/api/players", "/api/players/*").access(requires(permissionPolicy, ApiGroup.PLAYER_READ))
                        .requestMatchers(HttpMethod.PUT, "/api/players/*").access(requires(permissionPolicy, ApiGroup.PLAYER_UPDATE))
                        .requestMatchers(HttpMethod.POST, "/api/approvals").access(requires(permissionPolicy, ApiGroup.APPROVAL_REQUEST))
                        .requestMatchers(HttpMethod.GET, "/api/approvals", "/api/approvals/*").access(requires(permissionPolicy, ApiGroup.APPROVAL_READ))
                        .requestMatchers(HttpMethod.POST, "/api/approvals/*/approve", "/api/approvals/*/reject")
                                .access(requires(permissionPolicy, ApiGroup.APPROVAL_DECIDE))
                        .requestMatchers(HttpMethod.POST, "/api/approvals/*/cancel").access(requires(permissionPolicy, ApiGroup.APPROVAL_REQUEST))
                        // 위 규칙에 없는 /api 경로는 모두 거부한다. 새 API를 만들 때 규칙을 빠뜨려도 열려 버리지 않고
                        // 막혀서 바로 드러나게 하려는 것이다(기본 거부).
                        .requestMatchers("/api/**").denyAll()
                        .anyRequest().authenticated());
        return http.build();
    }

    private static ApiGroupAuthorizationManager requires(PermissionPolicy policy, ApiGroup group)
    {
        return new ApiGroupAuthorizationManager(policy, group);
    }

    /**
     * 암호 해시기. BCrypt는 호출할 때마다 임의의 salt를 섞고 느리게 계산하도록 만든 해시라서,
     * 같은 암호도 해시가 매번 다르고 무차별 대입이 어렵다.
     */
    @Bean
    public PasswordEncoder passwordEncoder()
    {
        return new BCryptPasswordEncoder();
    }
}
