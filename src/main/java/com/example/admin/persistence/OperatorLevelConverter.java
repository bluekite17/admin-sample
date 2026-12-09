package com.example.admin.persistence;

import com.example.admin.domain.model.OperatorLevel;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * OperatorLevel을 DB의 숫자 코드로 바꾸는 변환기. 코드는 enum이 가지고 있고(OperatorLevel#code),
 * 여기서는 JPA가 그 값을 쓰도록 이어 주기만 한다.
 */
@Converter
public class OperatorLevelConverter implements AttributeConverter<OperatorLevel, Integer>
{
    @Override
    public Integer convertToDatabaseColumn(OperatorLevel level)
    {
        return level == null ? null : level.code();
    }

    @Override
    public OperatorLevel convertToEntityAttribute(Integer code)
    {
        return code == null ? null : OperatorLevel.fromCode(code);
    }
}
