package com.example.admin.domain.model;

/**
 * 승인 요청의 상태. PENDING에서만 다른 상태로 바뀌고, 그 밖의 상태는 끝난 상태라 다시 바뀌지 않는다.
 */
public enum ApprovalStatus
{
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}
