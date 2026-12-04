package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.model.ApprovalType;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ApprovalTypeConverterTest
{
    private final ApprovalTypeConverter converter = new ApprovalTypeConverter();

    @ParameterizedTest
    @CsvSource({
            "STATUS_CHANGE, 100",
            "GEMS_ADJUST,   200"
    })
    @DisplayName("종류는 컨텐츠별 구간의 정해진 코드로 저장된다")
    void typeCodes(ApprovalType type, int code)
    {
        assertThat(converter.convertToDatabaseColumn(type)).isEqualTo(code);
    }

    @ParameterizedTest
    @EnumSource(ApprovalType.class)
    @DisplayName("모든 종류는 코드로 바꿨다가 되돌리면 같은 값이다")
    void roundTrip(ApprovalType type)
    {
        Integer code = converter.convertToDatabaseColumn(type);

        assertThat(converter.convertToEntityAttribute(code)).isEqualTo(type);
    }

    @Test
    @DisplayName("종류마다 코드가 서로 다르고, 컨텐츠마다 100 단위 구간이 다르다")
    void codesAreUniqueAndInSeparateBands()
    {
        var codes = Arrays.stream(ApprovalType.values()).map(converter::convertToDatabaseColumn)
                .toList();

        assertThat(codes).doesNotHaveDuplicates();
        // 지금은 컨텐츠마다 종류가 하나라, 종류 사이에 구간(code / 100)이 겹치지 않아야 한다.
        assertThat(codes.stream().map(code -> code / 100).distinct()).hasSameSizeAs(codes);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 101, 150, 300})
    @DisplayName("모르는 코드를 읽으면 예외가 난다")
    void unknownCodeIsRejected(int code)
    {
        assertThatThrownBy(() -> converter.convertToEntityAttribute(code))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(code));
    }

    @Test
    @DisplayName("null은 null로 바꾼다")
    void nullStaysNull()
    {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
