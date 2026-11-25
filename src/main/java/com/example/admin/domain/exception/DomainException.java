package com.example.admin.domain.exception;

/**
 * 비즈니스 규칙 위반을 나타내는 예외. 어떤 종류의 위반인지는 {@link ErrorCode}로 구분한다.
 */
public class DomainException extends RuntimeException
{
    private final ErrorCode errorCode;

    public DomainException(ErrorCode errorCode, String message)
    {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode()
    {
        return errorCode;
    }
}
