package com.example.admin.domain.model;

/**
 * 운영자 레벨. 레벨별로 쓸 수 있는 API 그룹은 권한 정책에서 정한다.
 * DISABLED는 비활성화된 운영자로, 어떤 API 그룹도 쓸 수 없다.
 */
public enum OperatorLevel
{
    DISABLED,
    VIEWER,
    OPERATOR,
    SUPERVISOR
}
