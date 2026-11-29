package com.example.admin.persistence;

import com.example.admin.domain.model.OperatorLevel;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * OperatorLevel을 DB의 숫자 코드로 바꾸는 변환기. 저장값이 enum 선언 순서에 묶이지 않도록
 * 명시적인 코드를 쓰고, 나중에 레벨이 끼어들 수 있게 10단위로 띄워 둔다.
 * 비활성(DISABLED)은 VIEWER 아래라서 0으로 둔다.
 */
@Converter
public class OperatorLevelConverter implements AttributeConverter<OperatorLevel, Integer>
{
    @Override
    public Integer convertToDatabaseColumn(OperatorLevel level)
    {
        if (level == null)
        {
            return null;
        }
        // switch 식은 모든 enum 값을 다뤄야 컴파일되므로, 레벨을 추가하면 코드 누락이 컴파일 오류로 드러난다.
        return switch (level)
        {
            case DISABLED -> 0;
            case VIEWER -> 10;
            case OPERATOR -> 20;
            case SUPERVISOR -> 30;
        };
    }

    @Override
    public OperatorLevel convertToEntityAttribute(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return switch (code)
        {
            case 0 -> OperatorLevel.DISABLED;
            case 10 -> OperatorLevel.VIEWER;
            case 20 -> OperatorLevel.OPERATOR;
            case 30 -> OperatorLevel.SUPERVISOR;
            default -> throw new IllegalArgumentException("Unknown operator level code: " + code);
        };
    }
}
