package com.example.admin.security;

import static com.example.admin.domain.model.OperatorLevel.DISABLED;
import static com.example.admin.domain.model.OperatorLevel.OPERATOR;
import static com.example.admin.domain.model.OperatorLevel.SUPERVISOR;
import static com.example.admin.domain.model.OperatorLevel.VIEWER;
import static com.example.admin.domain.permission.ApiGroup.APPROVAL_READ;
import static com.example.admin.domain.permission.ApiGroup.APPROVAL_REQUEST;
import static com.example.admin.domain.permission.ApiGroup.AUDIT_LOG_READ;
import static com.example.admin.domain.permission.ApiGroup.PLAYER_READ;
import static com.example.admin.domain.permission.ApiGroup.PLAYER_UPDATE;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.admin.domain.permission.ApiGroup;
import com.example.admin.domain.permission.PermissionPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 권한 표가 설정(app.auth.permissions)에서 읽혀 정책이 되는 과정을 확인한다.
 * 실제 application.properties의 값이 README와 테스트가 말하는 표와 같은지도 여기서 본다.
 */
class PermissionPropertiesTest
{
    @Configuration
    @EnableConfigurationProperties(PermissionProperties.class)
    static class Config
    {
        // SecurityConfig#permissionPolicy와 같은 방식으로 만든다.
        @Bean
        PermissionPolicy permissionPolicy(PermissionProperties properties)
        {
            return new PermissionPolicy(properties.levels());
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @Test
    @DisplayName("application.properties의 권한 표는 문서의 표와 같다")
    void shippedTableMatchesDocumentedTable()
    {
        runner.withInitializer(new ConfigDataApplicationContextInitializer()).run(context ->
        {
            PermissionPolicy policy = context.getBean(PermissionPolicy.class);

            assertThat(policy.groupsOf(DISABLED)).isEmpty();
            assertThat(policy.groupsOf(VIEWER)).containsExactlyInAnyOrder(PLAYER_READ, AUDIT_LOG_READ);
            assertThat(policy.groupsOf(OPERATOR)).containsExactlyInAnyOrder(
                    PLAYER_READ, AUDIT_LOG_READ, PLAYER_UPDATE, APPROVAL_REQUEST, APPROVAL_READ);
            assertThat(policy.groupsOf(SUPERVISOR)).containsExactlyInAnyOrder(ApiGroup.values());
        });
    }

    @Test
    @DisplayName("설정으로 정한 표가 그대로 정책이 된다 (공백과 쉼표 목록, 레벨 이름의 대소문자)")
    void bindsConfiguredValues()
    {
        runner.withPropertyValues(
                "app.auth.permissions.levels.viewer=PLAYER_READ",
                "app.auth.permissions.levels.OPERATOR= PLAYER_READ , PLAYER_UPDATE",
                "app.auth.permissions.levels.supervisor=").run(context ->
        {
            PermissionPolicy policy = context.getBean(PermissionPolicy.class);

            assertThat(policy.groupsOf(VIEWER)).containsExactly(PLAYER_READ);
            assertThat(policy.groupsOf(OPERATOR)).containsExactlyInAnyOrder(PLAYER_READ, PLAYER_UPDATE);
            assertThat(policy.groupsOf(SUPERVISOR)).isEmpty();
        });
    }

    @Test
    @DisplayName("설정이 없으면 시작하지 못한다")
    void missingConfigurationFailsStartup()
    {
        runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("레벨 하나가 빠지면 시작하지 못한다")
    void missingLevelFailsStartup()
    {
        runner.withPropertyValues(
                "app.auth.permissions.levels.viewer=PLAYER_READ",
                "app.auth.permissions.levels.operator=PLAYER_READ").run(context ->
                assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("모르는 그룹 이름이나 레벨 이름이면 시작하지 못한다")
    void unknownNamesFailStartup()
    {
        String[] valid = {
                "app.auth.permissions.levels.viewer=PLAYER_READ",
                "app.auth.permissions.levels.operator=PLAYER_READ",
                "app.auth.permissions.levels.supervisor=PLAYER_READ"};
        runner.withPropertyValues(valid).withPropertyValues("app.auth.permissions.levels.viewer=PLAYER_REED")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues(valid).withPropertyValues("app.auth.permissions.levels.superviser=PLAYER_READ")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("DISABLED에 그룹을 주면 시작하지 못한다")
    void disabledWithGroupsFailsStartup()
    {
        runner.withPropertyValues(
                "app.auth.permissions.levels.disabled=PLAYER_READ",
                "app.auth.permissions.levels.viewer=PLAYER_READ",
                "app.auth.permissions.levels.operator=PLAYER_READ",
                "app.auth.permissions.levels.supervisor=PLAYER_READ").run(context ->
                assertThat(context).hasFailed());
    }
}
