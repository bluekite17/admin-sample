package com.example.admin.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/**
 * 도메인 테스트에서 공통으로 쓰는 검증 도구.
 */
public final class DomainAssertions
{
    private DomainAssertions()
    {
    }

    /** 실행하면 INVALID_INPUT 도메인 예외가 발생하는지 확인한다. */
    public static void assertInvalidInput(ThrowingCallable action)
    {
        assertThatExceptionOfType(DomainException.class)
                .isThrownBy(action)
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    /** 실행하면 지정한 코드의 도메인 예외가 발생하는지 확인한다. */
    public static void assertDomainError(ErrorCode code, ThrowingCallable action)
    {
        assertThatExceptionOfType(DomainException.class)
                .isThrownBy(action)
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
