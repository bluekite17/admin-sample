package com.example.admin.security;

import com.example.admin.persistence.OperatorRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인 ID로 운영자를 찾아 Spring Security에 알려 주는 서비스. 암호 비교는 Spring Security가 한다.
 */
@Service
public class OperatorUserDetailsService implements UserDetailsService
{
    private final OperatorRepository operatorRepository;

    public OperatorUserDetailsService(OperatorRepository operatorRepository)
    {
        this.operatorRepository = operatorRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String loginId)
    {
        return operatorRepository.findByLoginId(loginId)
                .map(entity -> new OperatorPrincipal(entity.toDomain()))
                .orElseThrow(() -> new UsernameNotFoundException("Operator not found"));
    }
}
