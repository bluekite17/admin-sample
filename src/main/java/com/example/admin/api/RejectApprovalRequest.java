package com.example.admin.api;

/**
 * 승인 요청 거절 본문. 사유(reason)는 선택이고, 본문 자체를 생략하거나 {@code {}}를 보내도 된다.
 * 사유는 앞뒤 공백을 떼고 200자까지 받으며, 비어 있으면 없는 것으로 본다.
 * 정의되지 않은 필드는 400으로 거부한다.
 */
public record RejectApprovalRequest(String reason)
{
}
