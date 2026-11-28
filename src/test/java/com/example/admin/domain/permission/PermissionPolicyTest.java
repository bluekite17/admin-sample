package com.example.admin.domain.permission;

import static com.example.admin.domain.model.OperatorLevel.DISABLED;
import static com.example.admin.domain.model.OperatorLevel.OPERATOR;
import static com.example.admin.domain.model.OperatorLevel.SUPERVISOR;
import static com.example.admin.domain.model.OperatorLevel.VIEWER;
import static com.example.admin.domain.permission.ApiGroup.APPROVAL_DECIDE;
import static com.example.admin.domain.permission.ApiGroup.APPROVAL_READ;
import static com.example.admin.domain.permission.ApiGroup.APPROVAL_REQUEST;
import static com.example.admin.domain.permission.ApiGroup.AUDIT_LOG_READ;
import static com.example.admin.domain.permission.ApiGroup.PLAYER_READ;
import static com.example.admin.domain.permission.ApiGroup.PLAYER_UPDATE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.model.Operator;
import com.example.admin.domain.model.OperatorLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class PermissionPolicyTest
{
    private static Operator operator(long id, OperatorLevel level)
    {
        return new Operator(id, "operator" + id, "hash", level);
    }

    @Nested
    @DisplayName("레벨별 API 그룹")
    class GroupsOf
    {
        @Test
        @DisplayName("DISABLED는 어떤 그룹도 쓸 수 없다")
        void disabledHasNoGroups()
        {
            assertThat(PermissionPolicy.groupsOf(DISABLED)).isEmpty();
        }

        @Test
        @DisplayName("VIEWER는 조회 그룹만 쓸 수 있다")
        void viewerGroups()
        {
            assertThat(PermissionPolicy.groupsOf(VIEWER))
                    .containsExactlyInAnyOrder(PLAYER_READ, AUDIT_LOG_READ);
        }

        @Test
        @DisplayName("OPERATOR는 조회, 닉네임 수정, 결재 요청과 내역 조회를 쓸 수 있고 승인은 못 한다")
        void operatorGroups()
        {
            assertThat(PermissionPolicy.groupsOf(OPERATOR))
                    .containsExactlyInAnyOrder(
                            PLAYER_READ, AUDIT_LOG_READ, PLAYER_UPDATE, APPROVAL_REQUEST, APPROVAL_READ);
        }

        @Test
        @DisplayName("SUPERVISOR는 모든 그룹을 쓸 수 있다")
        void supervisorGroups()
        {
            assertThat(PermissionPolicy.groupsOf(SUPERVISOR)).containsExactlyInAnyOrder(ApiGroup.values());
        }

        @ParameterizedTest
        @EnumSource(OperatorLevel.class)
        @DisplayName("반환된 집합은 수정할 수 없다")
        void returnedSetIsUnmodifiable(OperatorLevel level)
        {
            assertThatThrownBy(() -> PermissionPolicy.groupsOf(level).add(PLAYER_UPDATE))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @ParameterizedTest
        @EnumSource(OperatorLevel.class)
        @DisplayName("상위 레벨은 하위 레벨의 그룹을 모두 포함한다")
        void higherLevelIncludesLowerLevelGroups(OperatorLevel level)
        {
            // enum 선언 순서가 곧 레벨 순서이므로, 바로 아래 레벨과 비교한다.
            if (level.ordinal() == 0)
            {
                return;
            }
            OperatorLevel lower = OperatorLevel.values()[level.ordinal() - 1];
            assertThat(PermissionPolicy.groupsOf(level)).containsAll(PermissionPolicy.groupsOf(lower));
        }
    }

    @Nested
    @DisplayName("그룹 사용 허용 여부")
    class Allows
    {
        @ParameterizedTest
        @CsvSource({
                "DISABLED,   PLAYER_READ,       false",
                "VIEWER,     PLAYER_READ,       true",
                "VIEWER,     PLAYER_UPDATE,     false",
                "OPERATOR,   PLAYER_UPDATE,     true",
                "OPERATOR,   APPROVAL_REQUEST,  true",
                "OPERATOR,   APPROVAL_DECIDE,   false",
                "SUPERVISOR, APPROVAL_DECIDE,   true"
        })
        void allowsFollowsLevelTable(OperatorLevel level, ApiGroup group, boolean expected)
        {
            assertThat(PermissionPolicy.allows(operator(1, level), group)).isEqualTo(expected);
        }

        @ParameterizedTest
        @EnumSource(OperatorLevel.class)
        @DisplayName("APPROVAL_DECIDE는 SUPERVISOR만 쓸 수 있다")
        void onlySupervisorCanDecide(OperatorLevel level)
        {
            assertThat(PermissionPolicy.allows(operator(1, level), APPROVAL_DECIDE))
                    .isEqualTo(level == SUPERVISOR);
        }
    }

    @Nested
    @DisplayName("줄 수 있는 레벨")
    class AssignableLevels
    {
        @ParameterizedTest
        @EnumSource(value = OperatorLevel.class, names = {"DISABLED", "VIEWER"})
        @DisplayName("DISABLED와 VIEWER는 어떤 레벨도 줄 수 없다")
        void lowLevelsAssignNothing(OperatorLevel level)
        {
            assertThat(PermissionPolicy.assignableLevels(level)).isEmpty();
        }

        @Test
        @DisplayName("OPERATOR는 VIEWER와 DISABLED만 줄 수 있다")
        void operatorAssignable()
        {
            assertThat(PermissionPolicy.assignableLevels(OPERATOR)).containsExactlyInAnyOrder(VIEWER, DISABLED);
        }

        @Test
        @DisplayName("SUPERVISOR는 OPERATOR, VIEWER, DISABLED를 줄 수 있다")
        void supervisorAssignable()
        {
            assertThat(PermissionPolicy.assignableLevels(SUPERVISOR))
                    .containsExactlyInAnyOrder(OPERATOR, VIEWER, DISABLED);
        }

        @ParameterizedTest
        @EnumSource(OperatorLevel.class)
        @DisplayName("SUPERVISOR 레벨은 누구도 줄 수 없다")
        void nobodyCanAssignSupervisor(OperatorLevel level)
        {
            assertThat(PermissionPolicy.assignableLevels(level)).doesNotContain(SUPERVISOR);
        }

        @ParameterizedTest
        @EnumSource(OperatorLevel.class)
        @DisplayName("자기 레벨 이상은 줄 수 없다")
        void cannotAssignOwnLevelOrHigher(OperatorLevel level)
        {
            assertThat(PermissionPolicy.assignableLevels(level))
                    .allSatisfy(assignable -> assertThat(assignable).isLessThan(level));
        }
    }

    @Nested
    @DisplayName("레벨 변경 가능 여부")
    class CanChangeLevel
    {
        @ParameterizedTest(name = "{0}가 {1} 대상을 {2}로 변경: {3}")
        @CsvSource({
                // 호출자, 대상 레벨, 새 레벨, 기대 결과
                "OPERATOR,   DISABLED,   VIEWER,     true",
                "OPERATOR,   VIEWER,     DISABLED,   true",
                "OPERATOR,   OPERATOR,   VIEWER,     true",
                "OPERATOR,   OPERATOR,   DISABLED,   true",
                "OPERATOR,   VIEWER,     OPERATOR,   false",
                "OPERATOR,   DISABLED,   OPERATOR,   false",
                "OPERATOR,   SUPERVISOR, VIEWER,     false",
                "OPERATOR,   SUPERVISOR, DISABLED,   false",
                "SUPERVISOR, DISABLED,   OPERATOR,   true",
                "SUPERVISOR, VIEWER,     OPERATOR,   true",
                "SUPERVISOR, OPERATOR,   DISABLED,   true",
                "SUPERVISOR, SUPERVISOR, OPERATOR,   true",
                "SUPERVISOR, SUPERVISOR, DISABLED,   true",
                "SUPERVISOR, OPERATOR,   SUPERVISOR, false",
                "SUPERVISOR, VIEWER,     SUPERVISOR, false"
        })
        @DisplayName("다른 운영자의 레벨 변경")
        void changeOtherOperator(OperatorLevel actor, OperatorLevel target, OperatorLevel newLevel, boolean expected)
        {
            assertThat(PermissionPolicy.canChangeLevel(operator(1, actor), operator(2, target), newLevel))
                    .isEqualTo(expected);
        }

        @ParameterizedTest(name = "{0}가 자기 자신을 {1}로 변경: {2}")
        @CsvSource({
                "OPERATOR,   VIEWER,     true",
                "OPERATOR,   DISABLED,   true",
                "OPERATOR,   OPERATOR,   false",
                "OPERATOR,   SUPERVISOR, false",
                "SUPERVISOR, OPERATOR,   true",
                "SUPERVISOR, DISABLED,   true",
                "SUPERVISOR, SUPERVISOR, false"
        })
        @DisplayName("자기 자신의 레벨 변경은 올릴 수 없고 내리는 것만 가능하다")
        void changeSelf(OperatorLevel level, OperatorLevel newLevel, boolean expected)
        {
            Operator self = operator(1, level);
            assertThat(PermissionPolicy.canChangeLevel(self, self, newLevel)).isEqualTo(expected);
        }

        @ParameterizedTest
        @EnumSource(value = OperatorLevel.class, names = {"DISABLED", "VIEWER"})
        @DisplayName("DISABLED와 VIEWER는 누구의 레벨도 바꿀 수 없다")
        void lowLevelsCannotChangeAnything(OperatorLevel actorLevel)
        {
            for (OperatorLevel target : OperatorLevel.values())
            {
                for (OperatorLevel newLevel : OperatorLevel.values())
                {
                    assertThat(PermissionPolicy.canChangeLevel(operator(1, actorLevel), operator(2, target), newLevel))
                            .isFalse();
                }
            }
        }

        @Test
        @DisplayName("어떤 호출자도 SUPERVISOR 레벨로는 바꿀 수 없다")
        void nobodyCanPromoteToSupervisor()
        {
            for (OperatorLevel actorLevel : OperatorLevel.values())
            {
                for (OperatorLevel target : OperatorLevel.values())
                {
                    assertThat(PermissionPolicy.canChangeLevel(operator(1, actorLevel), operator(2, target), SUPERVISOR))
                            .isFalse();
                }
            }
        }
    }
}
