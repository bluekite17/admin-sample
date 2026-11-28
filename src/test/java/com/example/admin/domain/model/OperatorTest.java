package com.example.admin.domain.model;

import static com.example.admin.domain.DomainAssertions.assertInvalidInput;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OperatorTest
{
    @Test
    @DisplayName("올바른 값으로 운영자를 만들 수 있다")
    void createsWithValidValues()
    {
        Operator operator = new Operator(1, "admin01", "hash", OperatorLevel.OPERATOR);

        assertThat(operator.id()).isEqualTo(1);
        assertThat(operator.loginId()).isEqualTo("admin01");
        assertThat(operator.level()).isEqualTo(OperatorLevel.OPERATOR);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("id는 양수여야 한다")
    void rejectsNonPositiveId(long id)
    {
        assertInvalidInput(() -> new Operator(id, "admin01", "hash", OperatorLevel.VIEWER));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("loginId는 비어 있을 수 없다")
    void rejectsBlankLoginId(String loginId)
    {
        assertInvalidInput(() -> new Operator(1, loginId, "hash", OperatorLevel.VIEWER));
    }

    @Test
    @DisplayName("loginId는 null일 수 없다")
    void rejectsNullLoginId()
    {
        assertInvalidInput(() -> new Operator(1, null, "hash", OperatorLevel.VIEWER));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("passwordHash는 비어 있을 수 없다")
    void rejectsBlankPasswordHash(String passwordHash)
    {
        assertInvalidInput(() -> new Operator(1, "admin01", passwordHash, OperatorLevel.VIEWER));
    }

    @Test
    @DisplayName("level은 null일 수 없다")
    void rejectsNullLevel()
    {
        assertInvalidInput(() -> new Operator(1, "admin01", "hash", null));
    }

    @Test
    @DisplayName("toString에는 암호 해시가 나오지 않는다")
    void toStringDoesNotExposePasswordHash()
    {
        Operator operator = new Operator(1, "admin01", "secret-hash-value", OperatorLevel.SUPERVISOR);

        assertThat(operator.toString())
                .doesNotContain("secret-hash-value")
                .contains("admin01", "SUPERVISOR");
    }
}
