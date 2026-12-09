package com.example.admin.domain.model;

/**
 * 운영자 레벨. 레벨별로 쓸 수 있는 API 그룹은 권한 정책에서 정한다.
 * DISABLED는 비활성화된 운영자로, 어떤 API 그룹도 쓸 수 없다.
 *
 * <p>각 레벨은 DB에 저장되는 코드를 가진다. 저장값이 선언 순서에 묶이지 않도록 명시적인 코드를 쓰고,
 * 나중에 레벨이 끼어들 수 있게 10단위로 띄워 둔다. 선언 순서는 레벨의 높낮이(compareTo)로 쓰이므로
 * 낮은 레벨부터 선언한다.
 */
public enum OperatorLevel
{
    DISABLED(0),
    VIEWER(10),
    OPERATOR(20),
    SUPERVISOR(30);

    private final int code;

    OperatorLevel(int code)
    {
        this.code = code;
    }

    public int code()
    {
        return code;
    }

    /** 저장된 코드에 해당하는 레벨을 찾는다. 모르는 코드는 데이터가 깨진 것이므로 예외로 알린다. */
    public static OperatorLevel fromCode(int code)
    {
        for (OperatorLevel level : values())
        {
            if (level.code == code)
            {
                return level;
            }
        }
        throw new IllegalArgumentException("Unknown operator level code: " + code);
    }
}
