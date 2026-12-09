package com.example.admin.domain.permission;

/**
 * API를 기능 단위로 묶은 그룹. 레벨별로 어떤 그룹을 쓸 수 있는지는 설정으로 정하고 {@link PermissionPolicy}가 확인한다.
 */
public enum ApiGroup
{
    PLAYER_READ,
    PLAYER_UPDATE,
    AUDIT_LOG_READ,
    APPROVAL_REQUEST,
    APPROVAL_DECIDE,
    APPROVAL_READ
}
