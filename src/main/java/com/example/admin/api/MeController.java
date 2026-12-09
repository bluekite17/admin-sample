package com.example.admin.api;

import com.example.admin.domain.permission.PermissionPolicy;
import com.example.admin.security.OperatorPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController
{
    private final PermissionPolicy permissionPolicy;

    public MeController(PermissionPolicy permissionPolicy)
    {
        this.permissionPolicy = permissionPolicy;
    }

    /**
     * 로그인한 본인의 레벨과 접근할 수 있는 API 그룹. 화면에서 메뉴를 보여 줄지 정하는 데 쓴다.
     * 인증 필터가 이번 요청에서 DB로 확인한 운영자를 그대로 쓰므로 최신 레벨이 반영된다.
     * 인증되지 않은 요청은 이 메서드에 오기 전에 401로 막힌다.
     */
    @GetMapping("/api/me")
    public MeResponse me(@AuthenticationPrincipal OperatorPrincipal principal)
    {
        return MeResponse.from(principal.operator(), permissionPolicy);
    }
}
