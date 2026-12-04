package com.example.admin.domain.exception;

/**
 * 도메인 규칙 위반의 종류. HTTP 상태로의 변환은 API 계층에서 한다.
 * 필요한 값은 해당 기능을 구현하는 단계에서 추가한다.
 */
public enum ErrorCode
{
    INVALID_INPUT,
    NOT_FOUND,
    AUTHENTICATION_FAILED,
    ACCESS_DENIED,

    /** 요청은 올바르지만 지금 상태와 맞지 않는다(이미 끝난 승인 요청을 다시 처리하는 경우 등). */
    CONFLICT
}
