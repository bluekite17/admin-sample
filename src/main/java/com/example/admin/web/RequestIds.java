package com.example.admin.web;

import org.slf4j.MDC;

/**
 * 요청 ID를 다루는 이름과 값. 요청 ID는 요청 하나를 로그와 응답에서 찾아내는 번호이고, 서버가 요청마다 만든다.
 * 클라이언트가 보낸 값은 받지 않는다. 받으면 길이와 문자를 검사해야 하고, 그래도 다른 요청의 ID를 흉내 내거나
 * 로그를 헷갈리게 하는 데 쓰일 수 있다.
 */
public final class RequestIds
{
    /** 응답 헤더 이름. 클라이언트와 운영자는 이 값으로 서버 로그에서 그 요청을 찾는다. */
    public static final String HEADER = "X-Request-Id";

    /** 로그의 MDC 키. 로그 패턴(logging.pattern.level)이 이 이름으로 값을 읽는다. */
    public static final String MDC_KEY = "requestId";

    private RequestIds()
    {
    }

    /**
     * 지금 처리 중인 요청의 ID. 요청 밖이거나 필터를 거치지 않았으면 null이다.
     * 값은 서버가 만든 UUID라서 JSON에 그대로 넣어도 안전하다.
     */
    public static String current()
    {
        return MDC.get(MDC_KEY);
    }
}
