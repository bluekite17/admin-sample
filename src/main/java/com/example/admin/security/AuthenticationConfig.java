package com.example.admin.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 로그인 ID와 암호를 확인하는 AuthenticationManager. SecurityConfig와 나눈 이유는,
 * 이쪽은 운영자 DB가 있어야 만들어져서 웹 계층만 띄우는 테스트에 끌려 들어가면 안 되기 때문이다.
 */
@Configuration
public class AuthenticationConfig
{
    /**
     * DaoAuthenticationProvider는 UserDetailsService로 사용자를 찾고 PasswordEncoder로 암호를 비교한다.
     * 사용자가 없을 때도 가짜 해시로 암호를 비교해, 응답 시간으로 계정 존재 여부를 알아내기 어렵게 한다.
     */
    @Bean
    public AuthenticationManager authenticationManager(
            UserDetailsService userDetailsService, PasswordEncoder passwordEncoder)
    {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }
}
