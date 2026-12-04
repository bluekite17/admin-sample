package com.example.admin.persistence;

import com.example.admin.domain.model.ApprovalType;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * ApprovalType을 DB의 숫자 코드로 바꾸는 변환기. 저장값이 enum 선언 순서에 묶이지 않도록 명시적인 코드를 쓴다.
 *
 * <p>코드는 수정 대상 컨텐츠별로 100 단위 구간을 나누어 준다. 같은 컨텐츠에 종류가 늘면 그 구간 안에서
 * 다음 번호를 쓰고, 새 컨텐츠는 다음 구간을 쓴다. 이 구간은 이 샘플을 위해 정한 약속이다.
 * <ul>
 *   <li>100번대: 플레이어 상태 (STATUS_CHANGE = 100)</li>
 *   <li>200번대: 플레이어 재화 (GEMS_ADJUST = 200)</li>
 * </ul>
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
        if (type == null)
        {
            return null;
        }
        // switch 식은 모든 enum 값을 다뤄야 컴파일되므로, 종류를 추가하면 코드 누락이 컴파일 오류로 드러난다.
        return switch (type)
        {
            case STATUS_CHANGE -> 100;
            case GEMS_ADJUST -> 200;
        };
    }

    @Override
    public ApprovalType convertToEntityAttribute(Integer code)
    {
        if (code == null)
        {
            return null;
        }
        return switch (code)
        {
            case 100 -> ApprovalType.STATUS_CHANGE;
            case 200 -> ApprovalType.GEMS_ADJUST;
            default -> throw new IllegalArgumentException("Unknown approval type code: " + code);
        };
    }
}
