package com.example.admin.service;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.security.IssuedToken;
import com.example.admin.security.OperatorPrincipal;
import com.example.admin.security.TokenStore;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

/**
 * 로그인 처리. 로그인 ID와 암호를 확인하고 통과하면 토큰을 발급한다.
 */
@Service
public class AuthService
{
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    // BCrypt는 암호의 앞 72바이트까지만 쓰므로, 그보다 긴 암호는 처음부터 받지 않는다.
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final int MAX_LOGIN_ID_LENGTH = 50;

    // 실패 이유(없는 계정, 틀린 암호, 비활성)와 상관없이 같은 문장을 내려, 응답으로 계정 상태를 알 수 없게 한다.
    private static final String LOGIN_FAILED_MESSAGE = "Invalid login id or password";

    private final AuthenticationManager authenticationManager;
    private final TokenStore tokenStore;

    public AuthService(AuthenticationManager authenticationManager, TokenStore tokenStore)
    {
        this.authenticationManager = authenticationManager;
        this.tokenStore = tokenStore;
    }

    /**
     * @param clientAddress 요청을 보낸 클라이언트의 주소. 로그인 실패 로그에만 쓴다(응답이나 토큰에는 넣지 않는다).
     *                      프록시 헤더(X-Forwarded-For)는 클라이언트가 조작할 수 있어 컨트롤러가 실제 연결 주소를 넘긴다.
     */
    public IssuedToken login(String loginId, String password, String clientAddress)
    {
        validateInput(loginId, password);

        Authentication authentication;
        try
        {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(loginId, password));
        }
        catch (AuthenticationException e)
        {
            // 입력한 로그인 ID는 로그에 남기지 않는다(줄바꿈 등을 섞어 로그를 위조할 수 있다).
            log.warn("Login failed: {}, clientAddress={}", e.getClass().getSimpleName(), clientAddress);
            throw loginFailed();
        }

        OperatorPrincipal principal = (OperatorPrincipal) authentication.getPrincipal();
        // 암호가 맞아도 비활성 운영자는 토큰을 받지 못한다. 암호를 확인한 뒤에 거부해야 응답 시간이 같다.
        if (principal.operator().level() == OperatorLevel.DISABLED)
        {
            log.warn("Login failed: disabled operator id={}, clientAddress={}", principal.operatorId(), clientAddress);
            throw loginFailed();
        }
        return tokenStore.issue(principal.operatorId());
    }

    /**
     * 로그아웃. 요청에 쓴 토큰을 폐기한다. 운영자당 토큰이 하나라서 그 운영자의 토큰은 모두 없어진다.
     * 토큰 값은 로그에 남기지 않고 운영자 ID만 남긴다.
     */
    public void logout(long operatorId, String token)
    {
        tokenStore.revoke(token);
        log.info("Logout: operatorId={}", operatorId);
    }

    private static void validateInput(String loginId, String password)
    {
        if (loginId == null || loginId.isBlank() || password == null || password.isEmpty())
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "loginId and password are required");
        }
        if (loginId.length() > MAX_LOGIN_ID_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES)
        {
            throw new DomainException(ErrorCode.INVALID_INPUT, "loginId or password is too long");
        }
    }

    private static DomainException loginFailed()
    {
        return new DomainException(ErrorCode.AUTHENTICATION_FAILED, LOGIN_FAILED_MESSAGE);
    }
}
