package com.example.admin.domain.model;

/**
 * 승인이 필요한 변경의 종류. 이 샘플을 위해 설계한 정책이다.
 * 닉네임 수정은 OPERATOR가 바로 할 수 있지만, 아래 변경은 SUPERVISOR의 승인을 받아야 적용된다.
 *
 * <p>각 종류는 DB에 저장되는 코드를 가진다. 저장값이 선언 순서에 묶이지 않도록 명시적인 코드를 쓴다.
 * 코드는 수정 대상 컨텐츠별로 100 단위 구간을 나누어 준다. 같은 컨텐츠에 종류가 늘면 그 구간 안에서
 * 다음 번호를 쓰고, 새 컨텐츠는 다음 구간을 쓴다. 이 구간은 이 샘플을 위해 정한 약속이다.
 * <ul>
 *   <li>100번대: 플레이어 상태 (STATUS_CHANGE = 100)</li>
 *   <li>200번대: 플레이어 재화 (GEMS_ADJUST = 200)</li>
 * </ul>
 */
public enum ApprovalType
{
    /** 플레이어의 상태(ACTIVE와 LOCKED)를 바꾼다. */
    STATUS_CHANGE(100),

    /** 플레이어의 재화(gems)를 늘리거나 줄인다. */
    GEMS_ADJUST(200);

    private final int code;

    ApprovalType(int code)
    {
        this.code = code;
    }

    public int code()
    {
        return code;
    }

    /** 저장된 코드에 해당하는 종류를 찾는다. 모르는 코드는 데이터가 깨진 것이므로 예외로 알린다. */
    public static ApprovalType fromCode(int code)
    {
        for (ApprovalType type : values())
        {
            if (type.code == code)
            {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown approval type code: " + code);
    }
}
