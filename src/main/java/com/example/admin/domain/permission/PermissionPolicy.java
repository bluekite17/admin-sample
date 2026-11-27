package com.example.admin.domain.permission;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 운영자 레벨별 권한 정책. 설정 파일이나 DB 없이 코드에 고정한다.
 */
public final class PermissionPolicy
{
    private PermissionPolicy()
    {
    }

    /**
     * 레벨이 쓸 수 있는 API 그룹. switch 식은 모든 enum 값을 다뤄야 컴파일되므로,
     * 레벨이 추가되면 여기서 컴파일 오류가 나 정책 누락을 막아 준다.
     */
    public static Set<ApiGroup> groupsOf(OperatorLevel level)
    {
        EnumSet<ApiGroup> groups = switch (level)
        {
            case DISABLED -> EnumSet.noneOf(ApiGroup.class);
            case VIEWER -> EnumSet.of(ApiGroup.PLAYER_READ, ApiGroup.AUDIT_LOG_READ);
            case OPERATOR -> EnumSet.of(
                    ApiGroup.PLAYER_READ, ApiGroup.AUDIT_LOG_READ,
                    ApiGroup.PLAYER_UPDATE, ApiGroup.APPROVAL_REQUEST, ApiGroup.APPROVAL_READ);
            case SUPERVISOR -> EnumSet.allOf(ApiGroup.class);
        };
        return Collections.unmodifiableSet(groups);
    }

    public static boolean allows(Operator operator, ApiGroup group)
    {
        return groupsOf(operator.level()).contains(group);
    }

    /**
     * 운영자가 새로 줄 수 있는 레벨. 자기 레벨보다 아래만 줄 수 있다.
     * OPERATOR는 VIEWER와 DISABLED, SUPERVISOR는 OPERATOR, VIEWER, DISABLED이다.
     * SUPERVISOR 레벨은 시스템(API) 밖에서만 지정하므로 누구도 줄 수 없다.
     */
    public static Set<OperatorLevel> assignableLevels(OperatorLevel actorLevel)
    {
        EnumSet<OperatorLevel> levels = switch (actorLevel)
        {
            case DISABLED, VIEWER -> EnumSet.noneOf(OperatorLevel.class);
            case OPERATOR -> EnumSet.of(OperatorLevel.DISABLED, OperatorLevel.VIEWER);
            case SUPERVISOR -> EnumSet.of(OperatorLevel.DISABLED, OperatorLevel.VIEWER, OperatorLevel.OPERATOR);
        };
        return Collections.unmodifiableSet(levels);
    }

    /**
     * 레벨 변경 가능 여부. 이 샘플에는 레벨 변경 API가 없고(레벨은 시드 데이터로만 정한다) 정책 규칙으로만 둔다.
     * - 새 레벨은 자기 레벨보다 아래여야 한다.
     * - 대상은 자기 레벨 이하여야 한다. 자기 자신과 같은 레벨의 운영자도 포함한다.
     */
    public static boolean canChangeLevel(Operator actor, Operator target, OperatorLevel newLevel)
    {
        // enum의 compareTo는 선언 순서(DISABLED < VIEWER < OPERATOR < SUPERVISOR)로 비교한다.
        return assignableLevels(actor.level()).contains(newLevel)
                && target.level().compareTo(actor.level()) <= 0;
    }
}
