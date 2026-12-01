package com.example.admin.api;

import com.example.admin.service.AuthService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
     * 필드가 빠졌거나 비었으면 400이다.
     */
    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request)
    {
        return LoginResponse.from(authService.login(request.loginId(), request.password()));
    }
}
