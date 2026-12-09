package com.example.admin.security;

import com.example.admin.domain.model.OperatorLevel;
import com.example.admin.domain.permission.ApiGroup;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 레벨별로 쓸 수 있는 API 그룹. application.properties의 app.auth.permissions.levels.* 값으로 정한다.
 * 키는 레벨 이름(viewer, operator, supervisor)이고 값은 API 그룹 이름을 쉼표로 이은 목록이다.
 * 모르는 레벨이나 그룹 이름은 바인딩 단계에서 시작 오류가 난다. 값이 규칙에 맞는지는
 * {@link com.example.admin.domain.permission.PermissionPolicy}가 확인한다.
 *
 * @param levels 레벨별 API 그룹. 설정이 없으면 빈 표이고, 그러면 PermissionPolicy가 시작 오류를 낸다.
 */
@ConfigurationProperties(prefix = "app.auth.permissions")
public record PermissionProperties(Map<OperatorLevel, Set<ApiGroup>> levels)
{
    public PermissionProperties
    {
        levels = levels == null ? Map.of() : levels;
    }
}
