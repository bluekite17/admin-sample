package com.example.admin.api;

import com.example.admin.domain.model.ApprovalType;
import com.example.admin.domain.model.PlayerStatus;

/**
 * 승인 요청 생성 본문. 종류에 따라 변경 내용 중 하나만 채운다.
 * <pre>
 * {"type":"STATUS_CHANGE","targetPlayerId":7,"newStatus":"LOCKED"}
 * {"type":"GEMS_ADJUST","targetPlayerId":7,"gemsDelta":-500}
 * </pre>
 * 요청한 운영자는 본문으로 받지 않고 토큰으로 확인한다. 정의되지 않은 필드는 400으로 거부한다.
 * 종류에 맞지 않는 필드를 함께 보내거나 빠뜨리면 도메인 검증이 400으로 거부한다.
 *
 * <p>값이 빠졌는지 구별하려고 숫자는 래퍼 타입(Long)으로 받는다. 기본형(long)이면 빠진 값이 0으로 들어온다.
 */
public record CreateApprovalRequest(
        ApprovalType type,
        Long targetPlayerId,
        PlayerStatus newStatus,
        Long gemsDelta)
{
}
