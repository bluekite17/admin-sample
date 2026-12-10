package com.example.admin.security;

import com.example.admin.web.RequestIds;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * Spring Security 필터 단계의 오류(401, 403)를 다른 오류 응답과 같은 모양으로 쓴다.
 * 이 단계의 오류는 컨트롤러 앞에서 발생해서 GlobalExceptionHandler가 받지 못한다.
 *
 * <p>JSON 라이브러리 없이 문자열로 만들므로, 넣는 값은 모두 코드에 고정된 문장과 enum 이름이어야 한다.
 * 요청에서 온 값은 넣지 않는다.
 */
final class ProblemResponses
{
    private ProblemResponses()
    {
    }

    /** {@code extraField}가 null이면 code까지만 쓴다. */
    static void write(
            HttpServletResponse response, HttpStatus status, String detail, String code,
            String extraField, String extraValue) throws IOException
    {
        StringBuilder body = new StringBuilder()
                .append("{\"type\":\"about:blank\",\"title\":\"").append(status.getReasonPhrase())
                .append("\",\"status\":").append(status.value())
                .append(",\"detail\":\"").append(detail)
                .append("\",\"code\":\"").append(code).append('"');
        if (extraField != null)
        {
            body.append(",\"").append(extraField).append("\":\"").append(extraValue).append('"');
        }
        // 요청 ID는 서버가 만든 UUID라서 문자열로 이어 붙여도 안전하다. 필터를 거치지 않았으면 없다.
        String requestId = RequestIds.current();
        if (requestId != null)
        {
            body.append(",\"requestId\":\"").append(requestId).append('"');
        }
        body.append('}');

        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(body.toString());
    }
}
