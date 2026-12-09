package com.example.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.admin.domain.model.OperatorLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class OperatorLevelConverterTest
{
    private final OperatorLevelConverter converter = new OperatorLevelConverter();

    @ParameterizedTest
    @CsvSource({
            "DISABLED,   0",
            "VIEWER,     10",
            "OPERATOR,   20",
            "SUPERVISOR, 30"
    })
    @DisplayName("레벨은 정해진 코드로 저장된다")
    void levelCodes(OperatorLevel level, int code)
    {
        assertThat(converter.convertToDatabaseColumn(level)).isEqualTo(code);
    }

    @ParameterizedTest
    @EnumSource(OperatorLevel.class)
    @DisplayName("모든 레벨은 코드로 바꿨다가 되돌리면 같은 값이다")
    void roundTrip(OperatorLevel level)
    {
        Integer code = converter.convertToDatabaseColumn(level);

        assertThat(converter.convertToEntityAttribute(code)).isEqualTo(level);
    }

    @Test
    @DisplayName("레벨은 선언 순서대로 코드도 커진다 (compareTo로 높낮이를 비교하기 때문)")
    void codesFollowDeclarationOrder()
    {
        var codes = java.util.Arrays.stream(OperatorLevel.values()).map(OperatorLevel::code).toList();

        assertThat(codes).isSorted().doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("모르는 코드를 읽으면 예외가 난다")
    void unknownCodeIsRejected()
    {
        assertThatThrownBy(() -> converter.convertToEntityAttribute(15))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("15");
    }

    @Test
    @DisplayName("null은 null로 바꾼다")
    void nullStaysNull()
    {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
