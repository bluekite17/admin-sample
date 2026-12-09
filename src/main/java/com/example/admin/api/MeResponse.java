package com.example.admin.api;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.permission.ApiGroup;
import com.example.admin.domain.permission.PermissionPolicy;
import java.util.List;

/**
 * 로그인한 본인의 정보. 본인의 로그인 ID와 레벨, 쓸 수 있는 API 그룹만 담는다.
 * 암호 해시, 다른 운영자 정보, 레벨별 전체 권한표는 담지 않는다.
 */
public record MeResponse(String loginId, OperatorLevel level, List<ApiGroup> apiGroups)
{
    public static MeResponse from(Operator operator, PermissionPolicy policy)
    {
        // 그룹 집합은 enum 선언 순서로 돌려주므로 응답 순서가 항상 같다.
        return new MeResponse(
                operator.loginId(), operator.level(), List.copyOf(policy.groupsOf(operator.level())));
    }
}
