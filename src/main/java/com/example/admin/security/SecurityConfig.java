package com.example.admin.security;

import com.example.admin.persistence.OperatorRepository;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
 * <p>로그인 경로를 뺀 모든 요청은 로그인(유효한 토큰)을 요구한다. 토큰을 확인하는 필터와 401 응답을 여기서 연결한다.
 * API 그룹별 접근 제어(403)는 이후 단계에서 더한다.
 */
@Configuration
@EnableConfigurationProperties(TokenProperties.class)
public class SecurityConfig
{
    /** 현재 시각을 돌려주는 시계. 토큰 만료 테스트에서 시간을 직접 움직일 수 있도록 빈으로 둔다. */
    @Bean
    public Clock clock()
    {
        return Clock.systemUTC();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, TokenStore tokenStore, OperatorRepository operatorRepository) throws Exception
    {
        http
                // CSRF는 브라우저가 쿠키를 자동으로 보내는 점을 노리는 공격이다.
                // 이 API는 쿠키가 아니라 Authorization 헤더의 토큰으로 인증할 것이라 CSRF 보호를 끈다.
                .csrf(AbstractHttpConfigurer::disable)
                // 서버가 HTTP 세션을 만들거나 쓰지 않는다.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 기본 로그아웃(/logout)은 세션용이라 쓰지 않는다. 토큰 폐기는 따로 만든다.
                .logout(AbstractHttpConfigurer::disable)
                // 인증 정보가 없거나 틀린 요청은 다른 오류 응답과 같은 모양의 401로 막는다.
                .exceptionHandling(handling -> handling.authenticationEntryPoint(new ProblemAuthenticationEntryPoint()))
                // 토큰 확인은 권한 검사보다 먼저 해야 하므로 Spring Security의 로그인 필터 자리 앞에 끼운다.
                .addFilterBefore(
                        new BearerTokenAuthenticationFilter(tokenStore, operatorRepository),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        // 로그인은 토큰이 없는 상태에서 하는 것이라 열어 둔다.
                        .requestMatchers("/api/auth/login").permitAll()
                        // 나머지는 모두 로그인해야 한다. 그룹별 접근 제어(403)는 14단계에서 더한다.
                        .anyRequest().authenticated());
        return http.build();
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
