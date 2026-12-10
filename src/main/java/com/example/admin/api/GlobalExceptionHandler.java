package com.example.admin.api;

import com.example.admin.domain.exception.DomainException;
import com.example.admin.domain.exception.ErrorCode;
import com.example.admin.web.RequestIds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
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
        return withRequestId(problem);
    }

    /**
     * 같은 데이터를 다른 요청이 먼저 바꾼 경우(낙관적 잠금 실패). 예를 들어 두 운영자가 같은 승인 요청을
     * 동시에 처리하면 먼저 끝낸 쪽만 반영되고 나머지는 여기로 온다. 다시 조회해서 확인하라는 뜻으로 409로 응답한다.
     * 내부 예외 메시지(테이블, 번호 등)는 응답에 싣지 않는다.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleStale(ObjectOptimisticLockingFailureException e)
    {
        log.warn("Concurrent modification rejected: entity={}", e.getPersistentClassName());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "The data was changed by another request. Please check the latest state and try again.");
        problem.setProperty("code", ErrorCode.CONFLICT.name());
        return withRequestId(problem);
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
        return withRequestId(problem);
    }

    /** Spring MVC가 만든 오류 응답에도 code를 붙여 모양을 맞춘다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request)
    {
        // 404, 405 같은 오류는 body가 null로 들어오고 부모 클래스가 안에서 ProblemDetail을 만든다.
        // 그래서 부모를 먼저 부른 뒤, 만들어진 응답 본문에 code를 붙인다.
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        logRejected(ex, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem)
        {
            if (problem.getProperties() == null || !problem.getProperties().containsKey("code"))
            {
                problem.setProperty("code", codeOf(statusCode));
            }
            withRequestId(problem);
        }
        return response;
    }

    /**
     * Spring MVC가 거부한 요청(깨진 JSON, 정의되지 않은 필드, 타입 불일치, 없는 경로, 허용되지 않는 메서드)을
     * 로그에 남긴다. 상태 코드, 예외 종류, 메서드, 경로만 남긴다.
     * 예외 메시지에는 클라이언트가 보낸 값(필드 이름이나 본문 조각)이 섞여 있을 수 있고, 그 값으로 로그를 위조하거나
     * 개인 정보가 남을 수 있어 싣지 않는다. 쿼리 문자열과 요청 본문도 남기지 않는다.
     * 서버 쪽 문제(5xx)는 원인을 찾을 수 있도록 스택 트레이스와 함께 error로 남긴다.
     */
    private void logRejected(Exception ex, HttpStatusCode statusCode, WebRequest request)
    {
        String target = request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getMethod() + " " + servletRequest.getRequest().getRequestURI()
                : "unknown";
        if (statusCode.is5xxServerError())
        {
            log.error("Request failed: status={}, request={}", statusCode.value(), target, ex);
        }
        else
        {
            log.warn("Request rejected: status={}, exception={}, request={}",
                    statusCode.value(), ex.getClass().getSimpleName(), target);
        }
    }

    /**
     * 오류 응답에 요청 ID를 싣는다. 클라이언트가 "이 요청 ID로 찾아 주세요"라고 알리면 운영자가 같은 ID가 찍힌
     * 서버 로그에서 원인을 찾을 수 있다. 요청 ID가 없으면(필터를 거치지 않은 경우) 싣지 않는다.
     */
    private static ProblemDetail withRequestId(ProblemDetail problem)
    {
        String requestId = RequestIds.current();
        if (requestId != null)
        {
            problem.setProperty("requestId", requestId);
        }
        return problem;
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
            case CONFLICT -> HttpStatus.CONFLICT;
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
