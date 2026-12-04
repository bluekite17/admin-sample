package com.example.admin.domain.model;

/**
 * 승인 요청의 상태. PENDING에서만 다른 상태로 바뀌고, 그 밖의 상태는 끝난 상태라 다시 바뀌지 않는다.
 *
 * <p>DB에는 선언 순서(ordinal)의 숫자로 저장된다. 값을 중간에 끼워 넣거나 순서를 바꾸지 말고, 새 값은 맨 뒤에 추가한다.
 */
public enum ApprovalStatus
{
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}
