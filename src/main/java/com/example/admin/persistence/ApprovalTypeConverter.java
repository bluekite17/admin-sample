package com.example.admin.persistence;

import com.example.admin.domain.model.ApprovalType;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * ApprovalType을 DB의 숫자 코드로 바꾸는 변환기. 코드와 구간 약속은 enum이 가지고 있고(ApprovalType#code),
 * 여기서는 JPA가 그 값을 쓰도록 이어 주기만 한다.
 *
 * <p>DB 컬럼은 Integer 코드를 쓰되, 엔티티의 컬럼 정의를 {@code int}로 지정한다
 * ({@link ApprovalRequestEntity#type} 참고). SQLite 방언과 Hibernate의 조합에서는 자동 번호(id) 컬럼이 있는 테이블에
 * 같은 {@code integer} 타입 컬럼이 함께 있으면 id 컬럼의 타입이 빠진 채 테이블이 만들어져 번호가 붙지 않는다.
 */
@Converter
public class ApprovalTypeConverter implements AttributeConverter<ApprovalType, Integer>
{
    @Override
    public Integer convertToDatabaseColumn(ApprovalType type)
    {
        return type == null ? null : type.code();
    }

    @Override
    public ApprovalType convertToEntityAttribute(Integer code)
    {
        return code == null ? null : ApprovalType.fromCode(code);
    }
}
