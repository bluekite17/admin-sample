package com.example.admin.domain.model;

/**
 * 승인이 필요한 변경의 종류. 이 샘플을 위해 설계한 정책이다.
 * DB에는 선언 순서가 아니라 ApprovalTypeConverter가 정한 코드로 저장된다.
 * 닉네임 수정은 OPERATOR가 바로 할 수 있지만, 아래 변경은 SUPERVISOR의 승인을 받아야 적용된다.
 */
public enum ApprovalType
{
    /** 플레이어의 상태(ACTIVE와 LOCKED)를 바꾼다. */
    STATUS_CHANGE,

    /** 플레이어의 재화(gems)를 늘리거나 줄인다. */
    GEMS_ADJUST
}
