package com.example.admin.domain.model;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;

/**
 * 모델의 생성자에서 쓰는 입력 검증 도구. 위반하면 {@link ErrorCode#INVALID_INPUT} 예외를 던진다.
 */
final class Preconditions
{
    private Preconditions()
    {
    }

    static <T> T notNull(T value, String name)
    {
        if (value == null)
        {
            throw invalid(name + " must not be null");
        }
        return value;
    }

    static String notBlank(String value, String name)
    {
        if (value == null || value.isBlank())
        {
            throw invalid(name + " must not be blank");
        }
        return value;
    }

    static long positive(long value, String name)
    {
        if (value <= 0)
        {
            throw invalid(name + " must be positive");
        }
        return value;
    }

    static long notNegative(long value, String name)
    {
        if (value < 0)
        {
            throw invalid(name + " must not be negative");
        }
        return value;
    }

    private static DomainException invalid(String message)
    {
        return new DomainException(ErrorCode.INVALID_INPUT, message);
    }
}
