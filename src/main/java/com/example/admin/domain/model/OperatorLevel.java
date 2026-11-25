package com.example.admin.domain.model;

/**
 * 운영자 레벨. 레벨별로 쓸 수 있는 API 그룹은 권한 정책에서 정한다.
 */
public enum OperatorLevel
{
    VIEWER,
    OPERATOR,
    SUPERVISOR
}
