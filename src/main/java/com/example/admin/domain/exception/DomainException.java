package com.example.admin.domain.exception;

/**
 * 비즈니스 규칙 위반을 나타내는 예외. 어떤 종류의 위반인지는 {@link ErrorCode}로 구분한다.
 *
 * <p>메시지는 API 응답에 그대로 실린다. 그래서 코드에서 직접 작성한 문장만 쓰고
 * (입력 값이나 ID를 끼워 넣는 것은 괜찮다), DB나 라이브러리 예외의 메시지, SQL, 파일 경로 같은
 * 내부 정보는 넣지 않는다.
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
