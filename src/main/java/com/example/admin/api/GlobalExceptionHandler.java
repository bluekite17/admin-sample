package com.example.admin.api;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 오류를 같은 모양의 응답으로 바꾼다. 형식은 RFC 9457의 {@link ProblemDetail}
 * (Content-Type: application/problem+json)이고, 이 프로젝트가 정한 {@code code} 필드를 더한다.
 *
 * <p>잘못된 JSON, 타입이 안 맞는 경로 값, 없는 경로처럼 Spring MVC가 직접 만드는 오류는
 * {@link ResponseEntityExceptionHandler}가 상태 코드를 정해 주고, 여기서는 {@code code}만 채운다.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler
{
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 도메인 규칙 위반. 메시지를 응답의 detail에 그대로 담는다.
     * DomainException의 메시지는 개발자가 직접 쓴 문장만 쓰기로 했으므로(DomainException 참고)
     * SQL이나 서버 경로 같은 서버 쪽 정보가 클라이언트에 나가지 않는다.
     */
    @ExceptionHandler(DomainException.class)
    public ProblemDetail handleDomain(DomainException e)
    {
        log.warn("Domain rule violated: code={}, message={}", e.getErrorCode(), e.getMessage());
        HttpStatus status = statusOf(e.getErrorCode());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setProperty("code", e.getErrorCode().name());
        return problem;
    }

    /**
     * 예상하지 못한 오류. 예외 메시지에는 SQL, 경로 같은 내부 정보가 들어 있을 수 있어
     * 응답에는 싣지 않고 로그에만 남긴다.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e)
    {
        log.error("Unhandled exception", e);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.");
        problem.setProperty("code", "INTERNAL_ERROR");
        return problem;
    }

    /** Spring MVC가 만든 오류 응답에도 code를 붙여 모양을 맞춘다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request)
    {
        // 404, 405 같은 오류는 body가 null로 들어오고 부모 클래스가 안에서 ProblemDetail을 만든다.
        // 그래서 부모를 먼저 부른 뒤, 만들어진 응답 본문에 code를 붙인다.
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code")))
        {
            problem.setProperty("code", codeOf(statusCode));
        }
        return response;
    }

    // switch 식이라 ErrorCode를 추가하고 여기를 빠뜨리면 컴파일 오류가 난다.
    private static HttpStatus statusOf(ErrorCode code)
    {
        return switch (code)
        {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case AUTHENTICATION_FAILED -> HttpStatus.UNAUTHORIZED;
            case ACCESS_DENIED -> HttpStatus.FORBIDDEN;
        };
    }

    // 400, 404는 도메인 ErrorCode와 같은 이름을 쓰고, 그 밖의 상태는 HTTP 상태 이름을 쓴다.
    private static String codeOf(HttpStatusCode status)
    {
        return switch (status.value())
        {
            case 400 -> ErrorCode.INVALID_INPUT.name();
            case 404 -> ErrorCode.NOT_FOUND.name();
            default ->
            {
                HttpStatus resolved = HttpStatus.resolve(status.value());
                yield resolved != null ? resolved.name() : "HTTP_" + status.value();
            }
        };
    }
}
