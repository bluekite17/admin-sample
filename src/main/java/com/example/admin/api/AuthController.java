package com.example.admin.api;

import com.example.admin.security.BearerTokenAuthenticationFilter;
import com.example.admin.security.OperatorPrincipal;
import com.example.admin.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController
{
    private final AuthService authService;

    public AuthController(AuthService authService)
    {
        this.authService = authService;
    }

    /**
     * 로그인. 성공하면 토큰을 돌려주고, 실패하면 이유와 상관없이 같은 401로 응답한다.
     * 필드가 빠졌거나 비었으면 400이다. 실패 로그에 남기도록 클라이언트의 실제 연결 주소(getRemoteAddr)를 넘긴다.
     * X-Forwarded-For 같은 헤더는 클라이언트가 마음대로 보낼 수 있어 읽지 않는다.
     */
    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request, HttpServletRequest httpRequest)
    {
        return LoginResponse.from(authService.login(request.loginId(), request.password(), httpRequest.getRemoteAddr()));
    }

    /**
     * 로그아웃. 이 요청에 쓴 토큰을 폐기하고 204로 응답한다. 로그인한 사람이면 레벨과 상관없이 쓸 수 있다.
     * 폐기한 토큰으로 다시 요청하면 401이다. 같은 운영자의 다른 토큰은 영향이 없다.
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal OperatorPrincipal principal, HttpServletRequest httpRequest)
    {
        authService.logout(principal.operatorId(), BearerTokenAuthenticationFilter.extractToken(httpRequest).orElse(null));
    }
}
