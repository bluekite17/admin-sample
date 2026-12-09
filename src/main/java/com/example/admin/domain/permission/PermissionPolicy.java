package com.example.admin.domain.permission;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 운영자 레벨별 권한 정책. 레벨별로 쓸 수 있는 API 그룹은 외부 데이터(설정)로 받고, 그 값을 검증해서 쥐고 있다.
 * 도메인은 설정이 어디서 오는지(파일, DB 등)를 모른다. 만드는 쪽이 레벨별 그룹 표를 넘겨 준다.
 *
 * <p>레벨 변경 규칙(assignableLevels, canChangeLevel)은 외부 데이터가 아니라 코드에 고정되어 있다.
 */
public final class PermissionPolicy
{
    private final Map<OperatorLevel, Set<ApiGroup>> groups;

    /**
     * @param groupsByLevel 레벨별로 쓸 수 있는 API 그룹. DISABLED를 뺀 모든 레벨이 있어야 하고(빠지면 설정 실수로
     *                      보고 거부한다), DISABLED는 어떤 그룹도 가질 수 없다. 그룹이 없는 레벨은 빈 집합으로 적는다.
     * @throws IllegalArgumentException 표가 위 규칙을 어길 때. 시작할 때 바로 실패해서 잘못된 정책으로 뜨지 않게 한다.
     */
    public PermissionPolicy(Map<OperatorLevel, ? extends Set<ApiGroup>> groupsByLevel)
    {
        if (groupsByLevel == null)
        {
            throw new IllegalArgumentException("permission table must not be null");
        }
        EnumMap<OperatorLevel, Set<ApiGroup>> copy = new EnumMap<>(OperatorLevel.class);
        for (OperatorLevel level : OperatorLevel.values())
        {
            Set<ApiGroup> configured = groupsByLevel.get(level);
            if (level == OperatorLevel.DISABLED)
            {
                if (configured != null && !configured.isEmpty())
                {
                    throw new IllegalArgumentException("DISABLED must not have any API group");
                }
                configured = EnumSet.noneOf(ApiGroup.class);
            }
            else if (configured == null)
            {
                throw new IllegalArgumentException("API groups are not configured for level " + level);
            }
            copy.put(level, Collections.unmodifiableSet(
                    configured.isEmpty() ? EnumSet.noneOf(ApiGroup.class) : EnumSet.copyOf(configured)));
        }
        this.groups = Collections.unmodifiableMap(copy);
    }

    /** 레벨이 쓸 수 있는 API 그룹. 돌려주는 집합은 수정할 수 없다. */
    public Set<ApiGroup> groupsOf(OperatorLevel level)
    {
        return groups.get(level);
    }

    public boolean allows(Operator operator, ApiGroup group)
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
